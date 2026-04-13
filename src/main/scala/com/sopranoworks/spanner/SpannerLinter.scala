package com.sopranoworks.spanner

import org.antlr.v4.runtime._
import com.sopranoworks.spanner.parser._
import scala.jdk.CollectionConverters._

case class SpannerLinterException(
  message: String,
  line: Int,
  column: Int,
  offendingToken: Option[String],
  expectedTokens: Set[String],
  fullSql: String
) extends RuntimeException(message) {
  
  override def getMessage: String = {
    val lines = fullSql.split("\n")
    val contextLine = if (line > 0 && line <= lines.length) lines(line - 1) else ""
    val pointer = " " * column + "^"
    val expectedMsg = if (expectedTokens.nonEmpty) s"\nExpected one of: ${expectedTokens.mkString(", ")}" else ""
    
    s"""Syntax error at line $line, column $column: $message
       |$contextLine
       |$pointer$expectedMsg""".stripMargin
  }
}

object SpannerLinter {
  /**
   * Parses the given SQL string and throws SpannerLinterException if there are syntax errors.
   */
  def lint(sql: String): Unit = {
    val charStream = CharStreams.fromString(sql)
    val lexer = new SpannerSQLLexer(charStream)
    val tokens = new CommonTokenStream(lexer)
    val parser = new SpannerSQLParser(tokens)

    val errorListener = new BaseErrorListener {
      override def syntaxError(
        recognizer: Recognizer[_, _],
        offendingSymbol: Any,
        line: Int,
        charPositionInLine: Int,
        msg: String,
        e: RecognitionException
      ): Unit = {
        val expected = Option(e)
          .map(_.getExpectedTokens.toList.asScala.map(i => recognizer.getVocabulary.getDisplayName(i)).toSet)
          .getOrElse(Set.empty)

        val offending = Option(offendingSymbol).collect { case t: Token => t.getText }

        throw SpannerLinterException(msg, line, charPositionInLine, offending, expected, sql)
      }
    }

    lexer.removeErrorListeners()
    lexer.addErrorListener(errorListener)
    parser.removeErrorListeners()
    parser.addErrorListener(errorListener)

    // Parse starting from sql_script rule
    parser.sql_script()
  }
}
