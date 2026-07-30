package db

import com.zaxxer.hikari.{HikariConfig, HikariDataSource}
import config.MysqlConfig
import slick.jdbc.MySQLProfile.api._

class DatabaseModule(mysqlConfig: MysqlConfig) {

  private val hikariConfig = new HikariConfig()
  hikariConfig.setJdbcUrl(mysqlConfig.url)
  hikariConfig.setUsername(mysqlConfig.user)
  hikariConfig.setPassword(mysqlConfig.password)
  hikariConfig.setDriverClassName(mysqlConfig.driver)
  hikariConfig.setMaximumPoolSize(mysqlConfig.poolSize)
  hikariConfig.setPoolName("lemmy-mysql-pool")
  hikariConfig.addDataSourceProperty("cachePrepStmts", "true")
  hikariConfig.addDataSourceProperty("prepStmtCacheSize", "250")
  hikariConfig.addDataSourceProperty("prepStmtCacheSqlLimit", "2048")

  private val dataSource = new HikariDataSource(hikariConfig)

  val db: Database = Database.forDataSource(dataSource, Some(mysqlConfig.poolSize))

  def close(): Unit = dataSource.close()
}

object DatabaseModule {
  def apply(mysqlConfig: MysqlConfig): DatabaseModule = new DatabaseModule(mysqlConfig)
}
