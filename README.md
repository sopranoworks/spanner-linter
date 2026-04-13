# Spanner Linter

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

A lightweight, standalone, and "dry" SQL linter for Google Cloud Spanner (GoogleSQL). Built with Scala and ANTLR4.

## Why this library?

Parsing Spanner SQL usually requires the heavy Google Cloud SDK or ZetaSQL libraries, which often bring complex Protobuf and gRPC version conflicts into your project. 

`spanner-linter` is:
- **Zero Dependencies:** No Google Cloud SDK, no ZetaSQL, no Protobuf.
- **Strictly Offline:** Runs entirely within your test process.
- **High Fidelity:** Supports advanced features like Spanner Graph (GQL), Protocol Buffer types, and complex operator precedence.

## Installation

Add the following to your `build.sbt`:

```scala
libraryDependencies += "com.sopranoworks" %% "spanner-linter" % "0.1.0-SNAPSHOT"
```

## Usage with Specs2

`spanner-linter` is best used within your test suite to validate SQL strings statically during the build process.

```scala
import org.specs2.mutable.Specification
import com.sopranoworks.spanner.{SpannerLinter, SpannerLinterException}

class SqlValidationSpec extends Specification {
  "My Application SQL" should {
    "be valid Spanner GoogleSQL" in {
      val sql = """
        |@{FORCE_INDEX=SingerByName}
        |SELECT SingerId, FirstName, LastName
        |FROM Singers
        |WHERE LastName = @lastName AND Active = TRUE
        |LIMIT 10
        |""".stripMargin

      SpannerLinter.check(sql) must not(throwA[SpannerLinterException])
    }
  }
}
```

## Detailed Error Reporting

When a syntax error occurs, the `SpannerLinterException` provides a structured and visual report to help you quickly identify and fix the issue.

### Example Output

If you provide an invalid SQL like `SELEC * FROM Singers`, the exception message will look like this:

```text
Syntax error at line 1, column 0: mismatched input 'SELEC' expecting {<EOF>, ';', '@{', SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, GRAPH, WITH}
SELEC * FROM Singers
^
Expected one of: <EOF>, ';', '@{', SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, GRAPH, WITH
```

The exception also contains structured fields for programmatic access:
- `line`: 1-based line number.
- `column`: 0-based column number.
- `offendingToken`: The exact text that caused the error (e.g., `Some("SELEC")`).
- `expectedTokens`: A set of human-readable names for expected tokens.
- `fullSql`: The original SQL string.

## Supported Features

This linter implements a high-fidelity ANTLR4 grammar for Spanner's GoogleSQL dialect, including:

- **DDL & DML:** Full support for `CREATE TABLE`, `ALTER`, `INSERT`, `UPDATE`, `DELETE`, and `CALL`.
- **Operator Precedence:** Correct 12-level precedence climbing matching official Spanner docs.
- **Spanner Graph (GQL):** Support for `GRAPH_TABLE` and graph predicates like `IS LABELED` and `PROPERTY_EXISTS`.
- **Protocol Buffers:** Field access `msg.field`, extensions `msg.(pkg.ext)`, and `NEW` constructor.
- **Complex Types:** Comprehensive support for `STRUCT`, `ARRAY`, `JSON`, and `INTERVAL` literals.
- **Advanced Expressions:** Scalar `WITH` expressions, `CASE/WHEN`, and nested subqueries.

## License

Copyright (c) 2026 [SopranoWorks](https://sopranoworks.com), Osamu Takahashi

Distributed under the **MIT License**. See `LICENSE` for more information.
