package com.jobv9n.commands

import java.util.UUID

//using id as the strinng for better UUIDs
interface Command {
    val commandId: String
}

sealed class CityCommand : Command {
    override val commandId: String = UUID.randomUUID().toString()
}

data class CreateCityCommand(
    val cityId: String = UUID.randomUUID().toString(),
    val name: String,
    val population: Int
) : CityCommand()

data class UpdateCityCommand(
    val cityId: String,
    val name: String,
    val population: Int
) : CityCommand()

data class DeleteCityCommand(
    val cityId: String
) : CityCommand()

