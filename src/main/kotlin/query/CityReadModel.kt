package com.jobv9n.query

import com.jobv9n.domain.CityCreatedEvent
import com.jobv9n.domain.CityDeletedEvent
import com.jobv9n.domain.CityUpdatedEvent
import com.jobv9n.eventsourcing.DomainEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection


@kotlinx.serialization.Serializable
data class CityReadModel(
    val id: String,
    val name: String,
    val population: Int,
    val version: Long,
    val isDeleted: Boolean = false
)

class CityReadModelRepository(private val connection: Connection) {

    companion object {
        private const val CREATE_READ_MODEL_TABLE = """
            CREATE TABLE IF NOT EXISTS city_read_model (
                id VARCHAR(255) PRIMARY KEY,
                name VARCHAR(255) NOT NULL,
                population INT NOT NULL,
                version BIGINT NOT NULL,
                is_deleted BOOLEAN NOT NULL DEFAULT FALSE
            )
        """

        private const val UPSERT_CITY = """
            MERGE INTO city_read_model (id, name, population, version, is_deleted)
            KEY(id)
            VALUES (?, ?, ?, ?, ?)
        """

        private const val SELECT_CITY_BY_ID = """
            SELECT id, name, population, version, is_deleted
            FROM city_read_model
            WHERE id = ? AND is_deleted = FALSE
        """

        private const val SELECT_ALL_CITIES = """
            SELECT id, name, population, version, is_deleted
            FROM city_read_model
            WHERE is_deleted = FALSE
        """
    }

    init {
        connection.createStatement().use { stmt ->
            stmt.executeUpdate(CREATE_READ_MODEL_TABLE)
        }
    }

    suspend fun applyEvent(event: DomainEvent) = withContext(Dispatchers.IO) {
        when (event) {
            is CityCreatedEvent -> {
                upsertCity(CityReadModel(
                    id = event.aggregateId,
                    name = event.name,
                    population = event.population,
                    version = event.version,
                    isDeleted = false
                ))
            }
            is CityUpdatedEvent -> {
                upsertCity(CityReadModel(
                    id = event.aggregateId,
                    name = event.name,
                    population = event.population,
                    version = event.version,
                    isDeleted = false
                ))
            }
            is CityDeletedEvent -> {
                upsertCity(CityReadModel(
                    id = event.aggregateId,
                    name = "",
                    population = 0,
                    version = event.version,
                    isDeleted = true
                ))
            }
        }
    }

    suspend fun findById(id: String): CityReadModel? = withContext(Dispatchers.IO) {
        val stmt = connection.prepareStatement(SELECT_CITY_BY_ID)
        stmt.setString(1, id)
        val resultSet = stmt.executeQuery()

        val city = if (resultSet.next()) {
            CityReadModel(
                id = resultSet.getString("id"),
                name = resultSet.getString("name"),
                population = resultSet.getInt("population"),
                version = resultSet.getLong("version"),
                isDeleted = resultSet.getBoolean("is_deleted")
            )
        } else {
            null
        }

        resultSet.close()
        stmt.close()
        city
    }

    //Get all cities
    suspend fun findAll(): List<CityReadModel> = withContext(Dispatchers.IO) {
        val cities = mutableListOf<CityReadModel>()
        val stmt = connection.prepareStatement(SELECT_ALL_CITIES)
        val resultSet = stmt.executeQuery()

        while (resultSet.next()) {
            cities.add(CityReadModel(
                id = resultSet.getString("id"),
                name = resultSet.getString("name"),
                population = resultSet.getInt("population"),
                version = resultSet.getLong("version"),
                isDeleted = resultSet.getBoolean("is_deleted")
            ))
        }

        resultSet.close()
        stmt.close()
        cities
    }

    private fun upsertCity(city: CityReadModel) {
        val stmt = connection.prepareStatement(UPSERT_CITY)
        stmt.setString(1, city.id)
        stmt.setString(2, city.name)
        stmt.setInt(3, city.population)
        stmt.setLong(4, city.version)
        stmt.setBoolean(5, city.isDeleted)
        stmt.executeUpdate()
        stmt.close()
    }


    suspend fun rebuildFromEvents(events: List<DomainEvent>) {
        events.forEach { event ->
            applyEvent(event)
        }
    }
}

