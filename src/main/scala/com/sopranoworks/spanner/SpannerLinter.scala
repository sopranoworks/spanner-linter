package com.sopranoworks.spanner

import org.antlr.v4.runtime._
import com.sopranoworks.spanner.parser._

case class SpannerLinterException(message: String, line: Int, column: Int)
  extends RuntimeException(s"Syntax error at line $line, column $column: $message")

object SpannerLinter {
  /**
   * Parses the given SQL string and throws SpannerLinterException if there are syntax errors.
   */
  def lint(sql: String): Unit = {
    val charStream = CharStreams.fromString(sql)
    val lexer = new SpannerSQLLexer(charStream)
    // Remove default error listeners to avoid console output
    lexer.removeErrorListeners()
    lexer.addErrorListener(new BaseErrorListener {
      override def syntaxError(
        recognizer: Recognizer[_, _],
        offendingSymbol: Any,
        line: Int,
        charPositionInLine: Int,
        msg: String,
        e: RecognitionException
      ): Unit = {
        throw SpannerLinterException(msg, line, charPositionInLine)
      }
    })

    val tokens = new CommonTokenStream(lexer)
    val parser = new SpannerSQLParser(tokens)

    parser.removeErrorListeners()
    parser.addErrorListener(new BaseErrorListener {
      override def syntaxError(
        recognizer: Recognizer[_, _],
        offendingSymbol: Any,
        line: Int,
        charPositionInLine: Int,
        msg: String,
        e: RecognitionException
      ): Unit = {
        throw SpannerLinterException(msg, line, charPositionInLine)
      }
    })

    // Parse starting from sql_script rule
    parser.sql_script()
  }
}
