package com.example.gestorempresa.ui.home

/** A project summary is a real destination, even when opened from its catalog detail. */
internal fun returnsToProjectFinance(previousDestination: String?, projectId: Long?): Boolean =
    previousDestination == "project-finance" && projectId != null
