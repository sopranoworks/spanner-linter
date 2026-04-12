name := "spanner-linter"
organization := "com.sopranoworks"
version := "0.1.0-SNAPSHOT"

scalaVersion := "2.13.12"

libraryDependencies ++= Seq(
  "org.antlr" % "antlr4-runtime" % "4.13.1",
  "org.specs2" %% "specs2-core" % "4.20.2" % Test
)

enablePlugins(Antlr4Plugin)

// ANTLR4 configurations
Antlr4 / antlr4Version := "4.13.1"
Antlr4 / antlr4PackageName := Some("com.sopranoworks.spanner.parser")
Antlr4 / antlr4GenListener := true
Antlr4 / antlr4GenVisitor := true
