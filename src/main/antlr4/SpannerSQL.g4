grammar SpannerSQL;

sql_script: (statement (';')?)* EOF;

statement
    : query_expression
    | graph_query_statement
    | with_clause? (
        insert_statement
      | update_statement
      | delete_statement
      | call_statement
    )
    | create_statement
    | alter_statement
    | drop_statement
    ;

with_clause: WITH common_table_expression (',' common_table_expression)*;
common_table_expression: identifier AS '(' select_statement ')';

select_statement
    : query_expression
    ;

graph_query_statement: with_clause? GRAPH identifier gql_query;

query_expression
    : with_clause? query_primary ( (UNION | INTERSECT | EXCEPT) (ALL | DISTINCT)? query_primary )*
      (ORDER BY order_by_clause)? (LIMIT limit_clause)?
    ;

query_primary
    : query_specification
    | '(' query_expression ')'
    ;

query_specification
    : (hint)? SELECT (ALL | DISTINCT)? (AS (STRUCT | VALUE))? (hint)? select_list (FROM from_clause)? (WHERE where_clause)? 
      (GROUP BY group_by_clause)?
    ;

// Core components
insert_statement
    : (hint)? INSERT (INTO)? identifier ('(' identifier_list ')')? (VALUES '(' expression_list ')' | select_statement)
    ;

update_statement
    : (hint)? UPDATE identifier SET update_item_list (WHERE where_clause)?
    ;

delete_statement
    : (hint)? DELETE (FROM)? identifier (WHERE where_clause)?
    ;

create_statement
    : CREATE (OR REPLACE)? (TEMPORARY | TEMP)? (TABLE | VIEW) (IF NOT EXISTS)? identifier 
      '(' column_definition_list ')' (PRIMARY KEY '(' primary_key_list ')')? (',' interleave_clause)?
    | CREATE (UNIQUE)? (NULL_FILTERED)? INDEX (IF NOT EXISTS)? identifier ON identifier '(' identifier_list ')' (STORING '(' identifier_list ')')? (',' interleave_clause)?
    ;

alter_statement
    : ALTER TABLE identifier (ADD | DROP | ALTER) (COLUMN)? identifier (column_type)?
    ;

drop_statement
    : DROP (TABLE | INDEX | VIEW) (IF EXISTS)? identifier
    ;

call_statement: CALL qualified_name '(' (expression_list)? ')';

// Core components
select_list: select_item (',' select_item)*;

select_item
    : '*' (wildcard_modifier)?
    | expression '.' '*' (wildcard_modifier)?
    | expression (AS? identifier)?
    ;

wildcard_modifier
    : EXCEPT '(' identifier_list ')' (REPLACE '(' replace_item_list ')')?
    | REPLACE '(' replace_item_list ')'
    ;

replace_item_list: replace_item (',' replace_item)*;
replace_item: expression (AS)? identifier;

from_clause: from_item (',' from_item)*;
from_item: table_source (join_clause)*;

table_source
    : (hint)? (table_name | graph_table_operator | '(' select_statement ')') (AS? identifier)? tablesample_clause?
    | UNNEST '(' expression ')' (AS? identifier)? (WITH OFFSET (AS? identifier)?)?
    ;

tablesample_clause
    : TABLESAMPLE (RESERVOIR | BERNOULLI) '(' expression (PERCENT | ROWS)? ')'
    ;

graph_table_operator: GRAPH_TABLE '(' identifier ',' gql_query ')';

gql_query: gql_clause ( (NEXT)? gql_clause )*;
gql_clause
    : FOR identifier IN expression
    | LET identifier '=' expression
    | FILTER expression
    | (OPTIONAL)? MATCH gql_pattern_list (WHERE expression)?
    | RETURN (ALL | DISTINCT)? gql_return_list (ORDER BY order_by_clause)? (LIMIT limit_clause)?
    ;

gql_pattern_list: gql_pattern (',' gql_pattern)*;
gql_pattern: (identifier '=')? gql_path_pattern;
gql_path_pattern: gql_node_pattern (gql_edge_pattern gql_node_pattern)*;

gql_node_pattern: '(' (identifier)? (':' gql_label_expression)? (gql_properties)? (WHERE expression)? ')';
gql_edge_pattern: (gql_left_arrow)? '-' '[' (identifier)? (':' gql_label_expression)? (gql_quantifier)? (gql_properties)? (WHERE expression)? ']' '-' (gql_right_arrow)?;

gql_label_expression: identifier ( '|' identifier )*;
gql_quantifier: '*' | '+' | '{' NUMERIC_LITERAL (',' (NUMERIC_LITERAL)?)? '}';

gql_left_arrow: '<';
gql_right_arrow: '>';

gql_properties: '{' gql_property_item (',' gql_property_item)* '}';
gql_property_item: identifier ':' expression;

gql_return_list: gql_return_item (',' gql_return_item)*;
gql_return_item: expression (AS identifier)?;

join_clause: (hint)? (join_type)? JOIN table_source (ON expression | USING '(' identifier_list ')')?;
join_type: INNER | LEFT (OUTER)? | RIGHT (OUTER)? | FULL (OUTER)? | CROSS;

where_clause: expression;

group_by_clause: (hint)? expression (',' expression)*;

order_by_clause: order_by_item (',' order_by_item)*;
order_by_item: expression (ASC | DESC)?;

limit_clause: (NUMERIC_LITERAL | parameter) (OFFSET (NUMERIC_LITERAL | parameter))?;

update_item_list: update_item (',' update_item)*;
update_item: identifier '=' expression;

identifier_list: identifier (',' identifier)*;

primary_key_list: primary_key_item (',' primary_key_item)*;
primary_key_item: identifier (ASC | DESC)?;

column_definition_list: column_definition (',' column_definition)*;
column_definition: identifier column_type (NOT NULL)? (OPTIONS '(' option_list ')')?;

column_type: (qualified_name | spanner_type) ('(' (NUMERIC_LITERAL | MAX) ')')? | array_type | struct_type;

spanner_type: INT64 | STRING | BYTES | DATE | TIMESTAMP | BOOL | FLOAT64 | NUMERIC | JSON | GRAPH_ELEMENT;

array_type: ARRAY '<' column_type '>';
struct_type: STRUCT '<' struct_type_list '>' ;
struct_field: (IDENTIFIER | BACKTICK_IDENTIFIER) column_type | column_type;

interleave_clause: INTERLEAVE IN PARENT identifier (ON DELETE (CASCADE | NO_ACTION))?;

option_list: option_item (',' option_item)*;
option_item: identifier '=' expression;

expression
    // 1. Field access, Subscript
    : expression '.' (identifier | '(' qualified_name ')')
    | expression '[' ( OFFSET | ORDINAL | SAFE_OFFSET | SAFE_ORDINAL )? expression ']'
    // 2. Function call
    | expression '(' ( '*' | expression_list )? ')'
    // 3. Unary
    | ( '+' | '-' | '~' ) expression
    // 4. Multiplicative, Concatenation
    | expression ( '*' | '/' | '||' ) expression
    // 5. Additive
    | expression ( '+' | '-' ) expression
    // 6. Bitwise shifts
    | expression ( '<' '<' | '>' '>' ) expression
    // 7. Bitwise AND
    | expression '&' expression
    // 8. Bitwise XOR
    | expression '^' expression
    // 9. Bitwise OR
    | expression '|' expression
    // 10. Comparison
    | expression comparison_operator expression
    | expression IS (NOT)? DISTINCT FROM expression
    | expression IS (NOT)? LABELED (identifier | '(' identifier_list ')')
    | expression IS (NOT)? SOURCE OF expression
    | expression PROPERTY_EXISTS identifier
    | expression IS (NOT)? (NULL | BOOLEAN_LITERAL)
    | expression (NOT)? LIKE expression
    | expression (NOT)? BETWEEN expression AND expression
    | expression (NOT)? IN '(' (expression_list | select_statement) ')'
    | expression (NOT)? IN UNNEST '(' expression ')'
    // 11. Logical NOT
    | NOT expression
    // 12. Logical AND
    | expression AND expression
    // 13. Logical OR
    | expression OR expression
    // Primary expressions
    | primary_expression
    ;

primary_expression
    : identifier
    | literal
    | parameter
    | struct_constructor
    | array_constructor
    | proto_constructor
    | cast_expression
    | with_expression
    | case_expression
    | '(' expression ')'
    | '(' select_statement ')'
    | EXISTS '(' select_statement ')'
    | ARRAY '(' select_statement ')'
    | VALUE '(' select_statement ')'
    ;

comparison_operator: '=' | '<>' | '!=' | '<' | '<=' | '>' | '>=';

with_expression: WITH '(' with_variable (',' with_variable)* ',' expression ')';
with_variable: identifier AS expression;

case_expression: CASE (expression)? (when_clause)+ (else_clause)? END;
when_clause: WHEN expression THEN expression;
else_clause: ELSE expression;

proto_constructor
    : NEW qualified_name '{' (proto_field_init_list)? '}'
    | NEW qualified_name '(' (proto_field_arg_list)? ')'
    ;

proto_field_init_list: proto_field_init (',' proto_field_init)*;
proto_field_init: identifier ':' expression;

proto_field_arg_list: proto_field_arg (',' proto_field_arg)*;
proto_field_arg: expression AS identifier;

cast_expression: CAST '(' expression AS column_type ')';

qualified_name: identifier ('.' identifier)*;

expression_list: expression (',' expression)*;

struct_constructor
    : STRUCT ( '<' struct_type_list '>' )? '(' (struct_field_expr_list)? ')'
    | '(' expression (',' expression)+ ')'
    ;

struct_type_list: struct_field (',' struct_field)*;

struct_field_expr_list: struct_field_expr (',' struct_field_expr)*;
struct_field_expr: expression (AS identifier)?;

array_constructor: (ARRAY ( '<' column_type '>' )?)? '[' (expression_list)? ']';

hint: '@{' hint_item (',' hint_item)* '}';
hint_item: (identifier '.')? identifier '=' (identifier | literal);

table_name: qualified_name;

identifier: IDENTIFIER | BACKTICK_IDENTIFIER | keyword;

literal
    : STRING_LITERAL 
    | RAW_STRING_LITERAL
    | BYTES_LITERAL
    | RAW_BYTES_LITERAL
    | NUMERIC_LITERAL 
    | BOOLEAN_LITERAL 
    | null_literal 
    | interval_literal 
    | typed_literal 
    | FLOAT_SPECIAL
    ;

null_literal: NULL;

typed_literal: (JSON | DATE | TIMESTAMP | NUMERIC) (STRING_LITERAL | RAW_STRING_LITERAL);

interval_literal
    : INTERVAL (expression) datetime_part
    | INTERVAL (STRING_LITERAL | RAW_STRING_LITERAL) datetime_part TO datetime_part
    ;

datetime_part: YEAR | QUARTER | MONTH | WEEK | DAY | HOUR | MINUTE | SECOND | MILLISECOND | MICROSECOND;

parameter: '@' identifier;

keyword: SELECT | FROM | WHERE | INSERT | INTO | VALUES | VALUE | UPDATE | SET | DELETE | CREATE | OR | REPLACE | TEMP | TEMPORARY | TABLE | INDEX | VIEW | IF | NOT | EXISTS | ALTER | DROP | ADD | COLUMN | GROUP | BY | ORDER | ASC | DESC | LIMIT | OFFSET | AS | JOIN | ON | USING | ARRAY | STRUCT | INTERLEAVE | IN | PARENT | CASCADE | NO_ACTION | NULL | OPTIONS | MAX | PRIMARY | KEY | UNIQUE | NULL_FILTERED | STORING | AND | INTERVAL | YEAR | QUARTER | MONTH | WEEK | DAY | HOUR | MINUTE | SECOND | MILLISECOND | MICROSECOND | TO | GRAPH_TABLE | MATCH | RETURN | GRAPH_ELEMENT | INNER | LEFT | OUTER | RIGHT | FULL | CROSS | CAST | NEW | CALL | UNNEST | ORDINAL | SAFE_OFFSET | SAFE_ORDINAL | LIKE | BETWEEN | IS | DISTINCT | LABELED | SOURCE | OF | PROPERTY_EXISTS | WITH | CASE | WHEN | THEN | ELSE | END | COALESCE | IFNULL | NULLIF | UNION | INTERSECT | EXCEPT | ALL | GRAPH | NEXT | FOR | FILTER | OPTIONAL | PROPERTY_GRAPH | LET | TABLESAMPLE | RESERVOIR | BERNOULLI | PERCENT | ROWS;

// Lexer Rules
SELECT: [sS][eE][lL][eE][cC][tT];
FROM: [fF][rR][oO][mM];
WHERE: [wW][hH][eE][rR][eE];
INSERT: [iI][nN][sS][eE][rR][tT];
INTO: [iI][nN][tT][oO];
VALUES: [vV][aA][lL][uU][eE][sS];
VALUE: [vV][aA][lL][uU][eE];
UPDATE: [uU][pP][dD][aA][tT][eE];
SET: [sS][eE][tT];
DELETE: [dD][eE][lL][eE][tT][eE];
CREATE: [cC][rR][eE][aA][tT][eE];
OR: [oO][rR];
REPLACE: [rR][eE][pP][lL][aA][cC][eE];
TEMP: [tT][eE][mM][pP];
TEMPORARY: [tT][eE][mM][pP][oO][rR][aA][rR][yY];
TABLE: [tT][aA][bB][lL][eE];
INDEX: [iI][nN][dD][eE][xX];
VIEW: [vV][iI][eE][wW];
IF: [iI][fF];
NOT: [nN][oO][tT];
EXISTS: [eE][xX][iI][sS][tT][sS];
ALTER: [aA][lL][tT][eE][rR];
DROP: [dD][rR][oO][pP];
ADD: [aA][dD][dD];
COLUMN: [cC][oO][lL][uU][mM][nN];
GROUP: [gG][rR][oO][uU][pP];
BY: [bB][yY];
ORDER: [oO][rR][dD][eE][rR];
ASC: [aA][sS][cC];
DESC: [dD][eE][sS][cC];
LIMIT: [lL][iI][mM][iI][tT];
OFFSET: [oO][fF][fF][sS][eE][tT];
AS: [aA][sS];
JOIN: [jJ][oO][iI][nN];
ON: [oO][nN];
USING: [uU][sS][iI][nN][gG];
ARRAY: [aA][rR][rR][aA][yY];
STRUCT: [sS][tT][rR][uU][cC][tT];
INTERLEAVE: [iI][nN][tT][eE][rR][lL][eE][aA][vV][eE];
IN: [iI][nN];
PARENT: [pP][aA][rR][eE][nN][tT];
CASCADE: [cC][aA][sS][cC][aA][dD][eE];
NO_ACTION: [nN][oO] [ \t\r\n]+ [aA][cC][tT][iI][oO][nN];
NULL: [nN][uU][lL][lL];
OPTIONS: [oO][pP][tT][iI][oO][nN][sS];
MAX: [mM][aA][xX];
PRIMARY: [pP][rR][iI][mM][aA][rR][yY];
KEY: [kK][eE][yY];
UNIQUE: [uU][nN][iI][qQ][uU][eE];
NULL_FILTERED: [nN][uU][lL][lL] [ \t\r\n]+ [fF][iI][lL][tT][eE][rR][eE][dD];
STORING: [sS][tT][oO][rR][iI][nN][gG];
TABLESAMPLE: [tT][aA][bB][lL][eE][sS][aA][mM][pP][lL][eE];
RESERVOIR: [rR][eE][sS][eE][rR][vV][oO][iI][rR];
BERNOULLI: [bB][eE][rR][nN][oO][uU][lL][lL][iI];
PERCENT: [pP][eE][rR][cC][eE][nN][tT];
ROWS: [rR][oO][wW][sS];

UNION: [uU][nN][iI][oO][nN];
INTERSECT: [iI][nN][tT][eE][rR][sS][eE][cC][tT];
EXCEPT: [eE][xX][cC][eE][pP][tT];
ALL: [aA][lL][lL];

WITH: [wW][iI][tT][hH];
CASE: [cC][aA][sS][eE];
WHEN: [wW][hH][eE][nN];
THEN: [tT][hH][eE][nN];
ELSE: [eE][lL][sS][eE];
END: [eE][nN][dD];
COALESCE: [cC][oO][aA][lL][eE][sS][cC][eE];
IFNULL: [iI][fF][nN][uU][lL][lL];
NULLIF: [nN][uU][lL][lL][iI][fF];

INTERVAL: [iI][nN][tT][eE][rR][vV][aA][lL];
YEAR: [yY][eE][aA][rR][sS]?;
QUARTER: [qQ][uU][aA][rR][tT][eE][rR][sS]?;
MONTH: [mM][oO][nN][tT][hH][sS]?;
WEEK: [wW][eE][eE][kK][sS]?;
DAY: [dD][aA][yY][sS]?;
HOUR: [hH][oO][uU][rR][sS]?;
MINUTE: [mM][iI][nN][uU][tT][eE][sS]?;
SECOND: [sS][eE][cC][oO][nN][dD][sS]?;
MILLISECOND: [mM][iI][lL][lL][iI][sS][eE][cC][oO][nN][dD][sS]?;
MICROSECOND: [mM][iI][cC][rR][oO][sS][eE][cC][oO][nN][dD][sS]?;
TO: [tT][oO];

GRAPH: [gG][rR][aA][pP][hH];
NEXT: [nN][eE][xX][tT];
FOR: [fF][oO][rR];
FILTER: [fF][iI][lL][tT][eE][rR];
OPTIONAL: [oO][pP][tT][iI][oO][nN][aA][lL];
PROPERTY_GRAPH: [pP][rR][oO][pP][eE][rR][tT][yY] '_' [gG][rR][aA][pP][hH];

GRAPH_TABLE: [gG][rR][aA][pP][hH] '_' [tT][aA][bB][lL][eE];
MATCH: [mM][aA][tT][cC][hH];
RETURN: [rR][eE][tT][uU][rR][nN];
LET: [lL][eE][tT];
GRAPH_ELEMENT: [gG][rR][aA][pP][hH] '_' [eE][lL][eE][mM][eE][nN][tT];

INNER: [iI][nN][nN][eE][rR];
LEFT: [lL][eE][fF][tT];
OUTER: [oO][uU][tT][eE][rR];
RIGHT: [rR][iI][gG][hH][tT];
FULL: [fF][uU][lL][lL];
CROSS: [cC][rR][oO][sS][sS];

CAST: [cC][aA][sS][tT];
NEW: [nN][eE][wW];
CALL: [cC][aA][lL][lL];
UNNEST: [uU][nN][nN][eE][sS][tT];
ORDINAL: [oO][rR][dD][iI][n][aA][lL];
SAFE_OFFSET: [sS][aA][fF][eE] '_' [oO][fF][fF][sS][eE][tT];
SAFE_ORDINAL: [sS][aA][fF][eE] '_' [oO][rR][dD][iI][n][aA][lL];
LIKE: [lL][iI][kK][eE];
BETWEEN: [bB][eE][tT][wW][eE][eE][nN];
IS: [iI][sS];
DISTINCT: [dD][iI][sS][tT][iI][nN][cC][tT];
LABELED: [lL][aA][bB][eE][lL][eE][dD];
SOURCE: [sS][oO][uU][rR][cC][eE];
OF: [oO][fF];
PROPERTY_EXISTS: [pP][rR][oO][pP][eE][rR][tT][yY] '_' [eE][xX][iI][sS][tT][sS];

INT64: [iI][nN][tT] '64';
STRING: [sS][tT][rR][iI][nN][gG];
BYTES: [bB][yY][tT][eE][sS];
DATE: [dD][aA][tT][eE];
TIMESTAMP: [tT][iI][mM][eE][sS][tT][aA][mM][pP];
BOOL: [bB][oO][oO][lL];
FLOAT64: [fF][lL][oO][aA][tT] '64';
NUMERIC: [nN][uU][mM][eE][rR][iI][cC];
JSON: [jJ][sS][oO][nN];

AND: [aA][nN][dD];

FLOAT_SPECIAL
    : [+-]? ( [iI][nN][fF] ([iI][nN][iI][tT][yY])? )
    | [nN][aA][nN]
    ;

BOOLEAN_LITERAL: [tT][rR][uU][eE] | [fF][aA][lL][sS][eE];

fragment HEX_DIGIT: [0-9a-fA-F];
fragment ESC_CHAR: [abfnrtv\\?"'`];
fragment ESC_OCTAL: [0-7] [0-7] [0-7];
fragment ESC_HEX: [xX] HEX_DIGIT HEX_DIGIT;
fragment ESC_UNICODE: 'u' HEX_DIGIT HEX_DIGIT HEX_DIGIT HEX_DIGIT | 'U' HEX_DIGIT HEX_DIGIT HEX_DIGIT HEX_DIGIT HEX_DIGIT HEX_DIGIT HEX_DIGIT HEX_DIGIT;

fragment ESC_SEQ: '\\' (ESC_CHAR | ESC_OCTAL | ESC_HEX);
fragment U_ESC_SEQ: '\\' ESC_UNICODE;

IDENTIFIER: [a-zA-Z_][a-zA-Z0-9_]*;

BACKTICK_IDENTIFIER: '`' ( ESC_SEQ | U_ESC_SEQ | ~[`\\\r\n] )* '`';

STRING_LITERAL
    : '\'' ( ESC_SEQ | U_ESC_SEQ | ~['\\\r\n] )* '\''
    | '"' ( ESC_SEQ | U_ESC_SEQ | ~["\\\r\n] )* '"'
    | '\'\'\'' ( ESC_SEQ | U_ESC_SEQ | ~['\\] | '\'' ~['\\] | '\'\'' ~['\\] )*? '\'\'\''
    | '"""' ( ESC_SEQ | U_ESC_SEQ | ~["\\] | '"' ~["\\] | '""' ~["\\] )*? '"""'
    ;

RAW_STRING_LITERAL
    : [rR] ( '\'' ( ~['\r\n] )* '\'' 
           | '"' ( ~["\r\n] )* '"' 
           | '\'\'\'' ( ~['] | '\'' ~['] | '\'\'' ~['] )*? '\'\'\'' 
           | '"""' ( ~["] | '"' ~["] | '""' ~["] )*? '"""' 
           )
    ;

BYTES_LITERAL
    : [bB] ( '\'' ( ESC_SEQ | ~['\\\r\n] )* '\''
           | '"' ( ESC_SEQ | ~["\\\r\n] )* '"'
           | '\'\'\'' ( ESC_SEQ | ~['\\] | '\'' ~['\\] | '\'\'' ~['\\] )*? '\'\'\''
           | '"""' ( ESC_SEQ | ~["\\] | '"' ~["\\] | '""' ~["\\] )*? '"""'
           )
    ;

RAW_BYTES_LITERAL
    : ( [bB] [rR] | [rR] [bB] ) 
            ( '\'' ( ~['\r\n] )* '\''
            | '"' ( ~["\r\n] )* '"'
            | '\'\'\'' ( ~['] | '\'' ~['] | '\'\'' ~['] )*? '\'\'\''
            | '"""' ( ~["] | '"' ~["] | '""' ~["] )*? '"""'
            )
    ;

NUMERIC_LITERAL: [0-9]+ ('.' [0-9]*)? ( [eE] [+-]? [0-9]+ )?
               | '.' [0-9]+ ( [eE] [+-]? [0-9]+ )?
               | '0' [xX] [0-9a-fA-F]+;

WS: [ \t\r\n]+ -> skip;
COMMENT: '--' ~[\r\n]* -> skip;
MULTI_LINE_COMMENT: '/*' .*? '*/' -> skip;

CONCAT: '||';
