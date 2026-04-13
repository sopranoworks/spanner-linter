package com.sopranoworks.spanner

import org.specs2.mutable.Specification

class SpannerLinterSpec extends Specification {
  "SpannerLinter" should {
    "validate a simple SELECT" in {
      val sql = "SELECT * FROM Singers"
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "validate a complex SELECT with hints and parameters" in {
      val sql = """
        |@{FORCE_INDEX=SingerByName}
        |SELECT SingerId, FirstName, LastName
        |FROM Singers
        |WHERE LastName = @lastName AND Active = TRUE
        |LIMIT 10 OFFSET @offset
        |""".stripMargin
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "validate STRUCT and ARRAY constructors" in {
      val sql = """
        |SELECT STRUCT<INT64, STRING>(1, 'abc'), ARRAY<STRING>['a', 'b', 'c']
        |FROM `MyTable`
        |""".stripMargin
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "validate DDL statements" in {
      val sql = """
        |CREATE TABLE Singers (
        |  SingerId INT64 NOT NULL,
        |  FirstName STRING(1024),
        |  LastName STRING(1024),
        |  SingerInfo BYTES(MAX),
        |  BirthDate DATE,
        |  Tags ARRAY<STRING(MAX)>
        |) PRIMARY KEY (SingerId);
        |""".stripMargin
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "fail on invalid SQL" in {
      val sql = "SELEC * FROM Singers"
      try {
        SpannerLinter.check(sql)
        failure("Should have thrown SpannerLinterException")
      } catch {
        case e: SpannerLinterException =>
          e.offendingToken must beSome("SELEC")
          e.line must_== 1
          // The exact expected tokens might vary, but it should not be empty for a parser error
          // Actually "SELEC" might be caught by the lexer if it doesn't match any token,
          // but here it probably matches an identifier.
          // If it's a parser error, expectedTokens should be populated.
          e.expectedTokens must not be empty
      }
      ok
    }

    "validate UPDATE with hints" in {
      val sql = "@{OPTIMIZER_VERSION=1} UPDATE Singers SET FirstName = 'John' WHERE SingerId = 1"
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "validate INSERT" in {
      val sql = "INSERT INTO Singers (SingerId, FirstName) VALUES (1, 'John')"
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }
    
    "validate INDEX creation" in {
      val sql = "CREATE UNIQUE INDEX SingersByFirstName ON Singers(FirstName) STORING (LastName)"
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "validate various string literal formats" in {
      val sqls = Seq(
        "SELECT 'single-quoted'",
        "SELECT \"double-quoted\"",
        "SELECT '''triple-single-quoted'''",
        "SELECT \"\"\"triple-double-quoted\"\"\"",
        "SELECT r'raw string'",
        "SELECT R\"raw string\"",
        "SELECT b'bytes'",
        "SELECT B\"bytes\"",
        "SELECT rb'raw bytes'",
        "SELECT br'''triple raw bytes'''",
        "SELECT 'escaped \\n \\t \\' \" \\\\'",
        "SELECT '''multi\nline'''",
        "SELECT \"\"\"multi\nline\"\"\""
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate scientific notation and hex literals" in {
      val sqls = Seq(
        "SELECT 123.456e-67",
        "SELECT .123E+45",
        "SELECT 0xABC123"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate interval literals" in {
      val sqls = Seq(
        "SELECT INTERVAL 1 DAY",
        "SELECT INTERVAL 1+1 HOUR",
        "SELECT INTERVAL '1-2' YEAR TO MONTH",
        "SELECT INTERVAL '01:02:03.456' HOUR TO SECOND"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate typed literals (JSON, DATE, TIMESTAMP)" in {
      val sqls = Seq(
        "SELECT JSON '{\"a\": 1}'",
        "SELECT DATE '2020-01-01'",
        "SELECT TIMESTAMP '2020-01-01 00:00:00'",
        "SELECT NUMERIC '123.456'"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate special floating point values (NaN, inf, -infinity)" in {
      val sqls = Seq(
        "SELECT nan",
        "SELECT inf",
        "SELECT +inf",
        "SELECT -inf",
        "SELECT infinity",
        "SELECT -infinity",
        "SELECT * FROM T ORDER BY F ASC"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate GRAPH_TABLE and GQL queries" in {
      val sql = """
        |SELECT gt.person_id, gt.account_id
        |FROM GRAPH_TABLE(
        |  FinGraph,
        |  MATCH (n:Person)-[e:Owns]->(a:Account)
        |  WHERE n.name = 'Alex'
        |  RETURN n.id AS person_id, a.id AS account_id
        |) AS gt
        |""".stripMargin
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "validate Protocol Buffer types and field access" in {
      val sqls = Seq(
        "SELECT msg.field FROM T",
        "SELECT msg.nested.field FROM T",
        "SELECT msg.(pkg.ext_field).sub_field FROM T",
        "SELECT msg.array_field[0] FROM T",
        "SELECT CAST('{}' AS some.package.Message)"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate data type examples from documentation" in {
      val sqls = Seq(
        "SELECT [1, 2, 3] AS numbers",
        "SELECT ['apple', 'pear', 'orange'] AS fruit",
        "SELECT [true, false, true] AS booleans",
        "SELECT ARRAY<FLOAT64>[1, 2, 3] AS floats",
        "SELECT GENERATE_ARRAY(11, 33, 2) AS odds",
        "SELECT GENERATE_DATE_ARRAY('2017-11-21', '2017-12-31', INTERVAL 1 WEEK) AS date_array",
        "SELECT (1, 2, 3) AS my_struct",
        "SELECT STRUCT(1 AS a, 'abc' AS b) AS my_named_struct",
        "SELECT STRUCT<x INT64, y STRING>(1, 'abc') AS my_typed_struct",
        "SELECT INTERVAL 1 YEAR",
        "SELECT INTERVAL 90 MINUTE",
        "SELECT INTERVAL '2-11' YEAR TO MONTH",
        "SELECT INTERVAL '8 20 17' MONTH TO HOUR",
        """
          |SELECT NEW googlesql.examples.music.Chart {
          |  rank: 1,
          |  chart_name: 'best hits'
          |}
          |""".stripMargin,
        """
          |SELECT NEW googlesql.examples.music.Album (
          |  'The Goldberg Variations' AS album_name,
          |  ['Aria', 'Var. 1'] AS song
          |)
          |""".stripMargin,
        "SELECT JSON '{\"name\": \"Alice\", \"age\": 30}'",
        "SELECT CAST('550e8400-e29b-41d4-a716-446655440000' AS STRING)"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate array literals" in {
      val sqls = Seq(
        "SELECT [1, 2, 3]",
        "SELECT ['a', 'b', 'c']",
        "SELECT ARRAY[1, 2, 3]",
        "SELECT ARRAY<INT64>[1, 2, 3]",
        "SELECT []",
        "SELECT [[]]",
        "SELECT ARRAY<ARRAY<INT64>>[[1, 2], [3, 4]]"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate CALL statement (Stored system procedures)" in {
      val sqls = Seq(
        "CALL cancel_query('12345')",
        "CALL sp_generate_optimizer_statistics_package('pkg')",
        "CALL sp_show_optimizer_statistics_packages()"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate operator precedence and complex expressions" in {
      val sqls = Seq(
        "SELECT 1 + 2 * 3",
        "SELECT (1 + 2) * 3",
        "SELECT 1 << 2 | 3 & 4",
        "SELECT 'a' || 'b' LIKE 'ab'",
        "SELECT 1 BETWEEN 0 AND 2 AND TRUE",
        "SELECT x IS NOT NULL AND x > 0",
        "SELECT x IN (1, 2, 3) OR x IN (SELECT id FROM T)",
        "SELECT arr[OFFSET(0)], arr[SAFE_ORDINAL(1)]",
        "SELECT NOT x AND y OR z",
        "SELECT -1 + ~2 * +3",
        "SELECT x IN UNNEST([1, 2, 3])",
        "SELECT 1 + 2 << 3",
        "SELECT 1 << 2 + 3",
        "SELECT x & y | z ^ w",
        "SELECT NOT x OR y AND z",
        "SELECT x + y = z",
        "SELECT x = y AND z = w",
        "SELECT x OR y AND NOT z",
        "SELECT a.b.c[OFFSET(0)](1, 2).d",
        "SELECT (a + b) * (c - d) / e || f",
        "SELECT x IS NULL OR x IS NOT TRUE AND y LIKE '%abc%'",
        "SELECT x BETWEEN 1 AND 10 OR x IN (20, 30) AND NOT y IS FALSE"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate DDL with Proto types" in {
      val sql = """
        |CREATE TABLE T (
        |  Id INT64 NOT NULL,
        |  Data some.package.Message,
        |  Status some.package.EnumType
        |) PRIMARY KEY (Id)
        |""".stripMargin
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "validate new comparison and predicate operators" in {
      val sqls = Seq(
        "SELECT x IS DISTINCT FROM y",
        "SELECT x IS NOT DISTINCT FROM y",
        "SELECT n IS LABELED Person",
        "SELECT n IS NOT LABELED Person",
        "SELECT n IS LABELED (Person, Employee)",
        "SELECT n IS NOT LABELED (Person, Employee)",
        "SELECT n IS SOURCE OF e",
        "SELECT n IS NOT SOURCE OF e",
        "SELECT n PROPERTY_EXISTS name",
        "SELECT n.id IS DISTINCT FROM 100",
        "SELECT n IS LABELED Person AND n PROPERTY_EXISTS name"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate Scalar WITH and Conditional Expressions" in {
      val sqls = Seq(
        "SELECT WITH(x AS 1, x + 1)",
        "SELECT WITH(x AS 1, y AS 2, x + y)",
        "SELECT CASE WHEN x > 0 THEN 'pos' ELSE 'neg' END",
        "SELECT CASE x WHEN 1 THEN 'one' WHEN 2 THEN 'two' ELSE 'other' END",
        "SELECT IF(x > 0, 'a', 'b')",
        "SELECT COALESCE(x, y, z)",
        "SELECT IFNULL(x, 0)",
        "SELECT NULLIF(x, y)",
        "SELECT WITH(a AS 10, b AS 20, CASE WHEN a > b THEN a ELSE b END)"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate Subqueries and Statement-level WITH (CTE)" in {
      val sqls = Seq(
        "SELECT (SELECT 1)",
        "SELECT * FROM Singers WHERE EXISTS(SELECT 1 FROM Albums WHERE Albums.SingerId = Singers.SingerId)",
        "SELECT ARRAY(SELECT 1 UNION ALL SELECT 2)",
        "SELECT VALUE(SELECT 1)",
        "WITH t AS (SELECT 1) SELECT * FROM t",
        "WITH t1 AS (SELECT 1), t2 AS (SELECT 2) SELECT * FROM t1 JOIN t2 ON TRUE",
        "WITH t AS (SELECT 1) INSERT INTO Singers (SingerId) SELECT * FROM t",
        "WITH t AS (SELECT 1) UPDATE Singers SET FirstName = 'John' WHERE SingerId IN (SELECT * FROM t)",
        "WITH t AS (SELECT 1) DELETE FROM Singers WHERE SingerId IN (SELECT * FROM t)",
        "WITH t AS (SELECT 1) CALL some_proc((SELECT * FROM t))"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate GQL linear segments and enhanced patterns" in {
      val sqls = Seq(
        """
          |SELECT gt.person_id, gt.account_id
          |FROM GRAPH_TABLE(
          |  FinGraph,
          |  MATCH (n:Person)-[e:Owns]->(a:Account)
          |  NEXT
          |  MATCH (a)-[:Transfer]->(b:Account)
          |  RETURN n.id AS person_id, b.id AS account_id
          |) AS gt
          |""".stripMargin,
        """
          |SELECT gt.name
          |FROM GRAPH_TABLE(
          |  FinGraph,
          |  FOR n IN [1, 2, 3]
          |  LET x = n * 2
          |  FILTER x > 2
          |  MATCH (p:Person {id: x})
          |  RETURN p.name
          |) AS gt
          |""".stripMargin,
        """
          |SELECT gt.path
          |FROM GRAPH_TABLE(
          |  FinGraph,
          |  MATCH p = (n:Person)-[:Owns]->(a:Account)
          |  RETURN p
          |) AS gt
          |""".stripMargin,
        """
          |SELECT gt.id
          |FROM GRAPH_TABLE(
          |  FinGraph,
          |  MATCH (n:Person|Account)
          |  RETURN n.id
          |) AS gt
          |""".stripMargin,
        """
          |SELECT gt.id
          |FROM GRAPH_TABLE(
          |  FinGraph,
          |  MATCH (n:Person)-[:Owns{1,3}]->(a:Account)
          |  RETURN a.id
          |) AS gt
          |""".stripMargin,
        """
          |SELECT gt.id
          |FROM GRAPH_TABLE(
          |  FinGraph,
          |  MATCH (n:Person)-[:Owns+]->(a:Account)
          |  RETURN a.id
          |) AS gt
          |""".stripMargin,
        """
          |SELECT gt.id
          |FROM GRAPH_TABLE(
          |  FinGraph,
          |  MATCH (n:Person)-[:Owns{1,5}]->(a:Account)
          |  RETURN a.id
          |) AS gt
          |""".stripMargin,
        """
          |SELECT gt.id
          |FROM GRAPH_TABLE(
          |  FinGraph,
          |  MATCH (n:Person)-[:Owns]->(a:Account)
          |  RETURN DISTINCT a.id ORDER BY a.id LIMIT 10
          |) AS gt
          |""".stripMargin
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate nested WITH and subqueries" in {
      val sqls = Seq(
        "SELECT * FROM (WITH t AS (SELECT 1) SELECT * FROM t)",
        "SELECT ARRAY(WITH t AS (SELECT 1) SELECT * FROM t)",
        "SELECT VALUE(WITH t AS (SELECT 1) SELECT * FROM t)",
        "WITH t1 AS (WITH t2 AS (SELECT 1) SELECT * FROM t2) SELECT * FROM t1",
        "WITH t1 AS (SELECT 1) SELECT * FROM (WITH t2 AS (SELECT 2) SELECT * FROM t2 JOIN t1 ON TRUE)",
        "SELECT a.b.c[OFFSET(0)].d FROM T",
        "WITH t AS (SELECT 1) GRAPH FinGraph MATCH (n:Person) RETURN n.id",
        "GRAPH FinGraph MATCH (n:Person) RETURN n.address.city[OFFSET(0)].zip"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate Interval & Field Access examples from documentation" in {
      val sqls = Seq(
        "SELECT STRUCT( STRUCT('Yonge Street' AS street, 'Canada' AS country) AS address).address.country",
        "SELECT [\"coffee\", \"tea\", \"milk\"] AS item_array, [\"coffee\", \"tea\", \"milk\"][OFFSET(0)] AS item_offset, [\"coffee\", \"tea\", \"milk\"][ORDINAL(1)] AS item_ordinal, [\"coffee\", \"tea\", \"milk\"][SAFE_OFFSET(6)] AS item_safe_offset",
        "SELECT json_value.class.students[0]['name'] AS first_student FROM UNNEST( [ JSON '{\"class\" : {\"students\" : [{\"name\" : \"Jane\"}]}}' ]) AS json_value",
        "SELECT DATE \"2021-05-20\" - DATE \"2020-04-19\" AS date_diff",
        "SELECT INTERVAL '1:2:3' HOUR TO SECOND * 10 AS mul1"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate GQL Linear Query examples" in {
      val sqls = Seq(
        "GRAPH FinGraph MATCH (a:Account)-[t:Transfers]->(b:Account) RETURN a.id, b.id",
        "GRAPH FinGraph MATCH p=(src:Account)-[t1:Transfers]->(mid:Account), q = (mid)-[t2:Transfers]->(dst:Account) LET full_path = p || q RETURN full_path",
        "GRAPH FinGraph MATCH (n:Person|Account WHERE PROPERTY_EXISTS(n, name)) RETURN n.name",
        "GRAPH FinGraph FOR n IN [1, 2, 3] NEXT MATCH (p:Person {id: n}) RETURN p.name",
        "GRAPH FinGraph MATCH (n:Person) FILTER n.age > 20 RETURN n.name"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate Complex Subquery examples from documentation" in {
      val sqls = Seq(
        "SELECT username FROM ( WITH result AS (SELECT * FROM NPCs) SELECT * FROM result)",
        "SELECT 'corba' IN (SELECT username FROM Players) AS result",
        "SELECT ARRAY(SELECT username FROM NPCs WHERE team = 'red') AS red"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate refactored SELECT and wildcard rules" in {
      val sqls = Seq(
        "SELECT AS STRUCT 1 AS a, 2 AS b",
        "SELECT AS VALUE STRUCT(1 AS a, 2 AS b)",
        "SELECT * EXCEPT (a, b) FROM T",
        "SELECT * REPLACE (a + 1 AS a, b * 2 AS b) FROM T",
        "SELECT * EXCEPT (a) REPLACE (b + 1 AS b) FROM T",
        "SELECT t.* FROM T AS t",
        "SELECT t.* EXCEPT (a) FROM T AS t",
        "SELECT t.* REPLACE (a + 1 AS a) FROM T AS t",
        "SELECT t.* EXCEPT (a) REPLACE (b + 1 AS b) FROM T AS t",
        "SELECT a.b.* FROM T",
        "SELECT a.b.* EXCEPT (c) FROM T",
        "SELECT AS STRUCT * FROM T",
        "SELECT a b FROM T",
        "SELECT a AS b FROM T"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "validate advanced query syntax from documentation" in {
      val sqls = Seq(
        "SELECT * EXCEPT (order_id) FROM orders",
        "SELECT * REPLACE (quantity/2 AS quantity) FROM orders",
        "SELECT Roster.LastName, TeamMascot.Mascot FROM Roster JOIN TeamMascot ON Roster.SchoolID = TeamMascot.SchoolID",
        "SELECT * FROM UNNEST ([10,20,30]) as numbers WITH OFFSET",
        "SELECT MessageId FROM Messages TABLESAMPLE RESERVOIR (100 ROWS)",
        "SELECT AS STRUCT 1 x, 2, 3",
        "SELECT AS VALUE STRUCT(1 AS x, 2, 3)",
        "SELECT l.location.* FROM locations l",
        "SELECT proto_value FROM UNNEST( ARRAY<googlesql.examples.music.Album>[ NEW googlesql.examples.music.Album ( 'The Goldberg Variations' AS album_name, ['Aria', 'Var. 1'] AS song ) ] ) AS proto_value"
      )
      sqls.foreach { sql =>
        SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
      }
      ok
    }

    "provide detailed error information in the exception" in {
      val sql = "SELEC * FROM T"
      try {
        SpannerLinter.check(sql)
        failure("Should have thrown SpannerLinterException")
      } catch {
        case e: SpannerLinterException =>
          e.line must_== 1
          e.column must_== 0
          e.offendingToken must beSome("SELEC")
          // Check visual report
          val msg = e.getMessage
          msg must contain("SELEC * FROM T")
          msg must contain("^")
          msg must contain("Expected one of")
          // Verify no class name in toString
          e.toString must not(contain("SpannerLinterException"))
      }
      ok
    }

    "handle multi-line errors correctly" in {
      val sql = """SELECT *
                  |FROM
                  |  (SELECT 1)
                  |WHERE x IS LABELED""".stripMargin
      try {
        SpannerLinter.check(sql)
        failure("Should have thrown SpannerLinterException")
      } catch {
        case e: SpannerLinterException =>
          e.line must_== 4
          e.getMessage must contain("WHERE x IS LABELED")
      }
      ok
    }

    "handle very long lines by windowing the error context" in {
      val longSql = "SELECT " + "a, " * 500 + "d9ca38e @"
      try {
        SpannerLinter.check(longSql)
        failure("Should have thrown SpannerLinterException")
      } catch {
        case e: SpannerLinterException =>
          val msg = e.getMessage
          msg must contain("...")
          msg must contain("d9ca38e")
          msg must contain("^")
          // Ensure the pointer is correctly aligned within the window
          val lines = msg.split("\n")
          val contextLine = lines(1)
          val pointerLine = lines(2)
          // Find the last index of @ in the context line
          val charIdx = contextLine.indexOf("@")
          charIdx must be_>=(0)
          pointerLine.indexOf("^") must_== charIdx
      }
      ok
    }

    "validate Unicode escapes in backtick identifiers" in {
      val sql = "SELECT `col\\u0020name` FROM T"
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "validate scoped hints and various placements" in {
      val sql = """
        |SELECT @{spanner.optimizer_version=1} *
        |FROM @{FORCE_INDEX=Index} MyTable
        |JOIN @{JOIN_METHOD=HASH_JOIN} Other ON TRUE
        |GROUP BY @{HINT=1} Col1
        |""".stripMargin
      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }

    "fail on Unicode escapes in byte literals" in {
      val sql = "SELECT b'\\u0041'"
      SpannerLinter.check(sql) must throwA[SpannerLinterException]
    }
  }
}
