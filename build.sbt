ThisBuild / version := "0.1.0-SNAPSHOT"

// 使用 Scala 2.13.13，与当前选用的 Akka 2.7.x / Akka HTTP 10.5.x 版本兼容
ThisBuild / scalaVersion := "2.13.13"

lazy val root = (project in file("."))
  .settings(
    name := "lemmy-scala-backend",
    ThisBuild / resolvers ++= Seq(
      Resolver.mavenCentral,
      "Typesafe Releases" at "https://repo.typesafe.com/typesafe/releases/"
    ),
    // 为了便于调试和让 `sbt run` 持续运行，这里不再 fork 新的 JVM
    Compile / run / fork := false,
    libraryDependencies ++= {
      val akkaVersion     = "2.7.0"
      val akkaHttpVersion = "10.5.3"

      Seq(
        // Akka HTTP & Akka Streams
        "com.typesafe.akka" %% "akka-actor-typed"     % akkaVersion,
        "com.typesafe.akka" %% "akka-stream"          % akkaVersion,
        "com.typesafe.akka" %% "akka-http"            % akkaHttpVersion,
        "com.typesafe.akka" %% "akka-http-spray-json" % akkaHttpVersion,

        // Slick + MySQL
        "com.typesafe.slick"  %% "slick"              % "3.5.1",
        "com.typesafe.slick"  %% "slick-hikaricp"     % "3.5.1",
        "mysql"               %  "mysql-connector-java" % "8.0.33",

        // 配置文件
        "com.typesafe" % "config" % "1.4.3",

        // 日志实现（1.2.x 兼容 Java 8，避免 UnsupportedClassVersionError）
        "ch.qos.logback" % "logback-classic" % "1.2.13",

        // Redis 客户端（可选：用于缓存）
        "net.debasishg" %% "redisclient" % "3.42",

        // 测试依赖
        "org.scalatest" %% "scalatest" % "3.2.19" % Test
      )
    }
  )
