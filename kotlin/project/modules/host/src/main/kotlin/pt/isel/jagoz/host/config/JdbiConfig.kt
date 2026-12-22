package pt.isel.jagoz.host.config

import org.jdbi.v3.core.Jdbi
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.ComponentScan
import org.springframework.context.annotation.Configuration
import pt.isel.jagoz.repository.jdbi.configureWithAppRequirements
import javax.sql.DataSource

@Configuration
@ComponentScan(basePackages = ["pt.isel.jagoz"])
class JdbiConfig {
    // DataSource gerido pelo Spring Boot (pool HikariCP, configurado via spring.datasource.*).
    @Bean
    fun jdbi(dataSource: DataSource) =
        Jdbi
            .create(dataSource)
            .configureWithAppRequirements()
}
