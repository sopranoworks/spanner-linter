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
  
  // Suppress stack trace to keep the output clean
  override def fillInStackTrace(): Throwable = this

  // Prevent class name prefix in output
  override def toString: String = getMessage

  override def getMessage: String = {
    val lines = fullSql.split("\n")
    val visualReport = if (line > 0 && line <= lines.length) {
      val rawLine = lines(line - 1)
      
      // Window the line if it's too long
      val windowSize = 80
      val halfWindow = windowSize / 2
      val (displayLine, pointerPos, prefix) = if (rawLine.length > windowSize) {
        val start = Math.max(0, column - halfWindow)
        val end = Math.min(rawLine.length, start + windowSize)
        val actualStart = if (end == rawLine.length) Math.max(0, rawLine.length - windowSize) else start
        
        val snippet = rawLine.substring(actualStart, Math.min(rawLine.length, actualStart + windowSize))
        val p = column - actualStart
        val pre = if (actualStart > 0) "..." else ""
        val suf = if (actualStart + windowSize < rawLine.length) "..." else ""
        (pre + snippet + suf, p + pre.length, pre)
      } else {
        (rawLine, column, "")
      }
      
      val pointer = " " * pointerPos + "^"
      s"\n$displayLine\n$pointer"
    } else ""

    val expectedMsg = if (expectedTokens.nonEmpty) s"\nExpected one of: ${expectedTokens.mkString(", ")}" else ""
    
    s"Syntax error at line $line, column $column: $message$visualReport$expectedMsg"
  }
}

object SpannerLinter {
  /**
   * Parses the given SQL string and throws SpannerLinterException if there are syntax errors.
   */
  def check(sql: String): Unit = {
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
