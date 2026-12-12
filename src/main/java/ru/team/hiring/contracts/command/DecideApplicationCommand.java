package ru.team.hiring.contracts.command;

import ru.team.hiring.contracts.model.Decision;

public record DecideApplicationCommand(Decision decision, String reason) { }
