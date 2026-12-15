package com.framed.clone.filter

data class FilmPreset(
    val name: String,
    val tintR: Float,
    val tintG: Float,
    val tintB: Float,
    val contrast: Float,
    val warmth: Float,
    val fade: Float,
    val grain: Float,
    val halation: Float,
    val leak: Float
)

val FILM_PRESETS = listOf(
    FilmPreset("Original", 0f, 0f, 0f, 1.00f, 0f, 0.00f, 0.00f, 0f, 0f),
    FilmPreset("Kodachrome", 0.08f, 0.02f, -0.05f, 1.18f, 0.12f, 0.02f, 0.18f, 0.25f, 0.05f),
    FilmPreset("Portra", 0.06f, 0.03f, 0.01f, 0.95f, 0.08f, 0.10f, 0.12f, 0.15f, 0.00f),
    FilmPreset("CineStill", -0.04f, 0.02f, 0.09f, 1.05f, 0.05f, 0.05f, 0.22f, 0.60f, 0.35f),
    FilmPreset("Faded", 0.05f, 0.04f, 0.03f, 0.85f, 0.00f, 0.22f, 0.30f, 0.10f, 0.10f),
    FilmPreset("Midnight", -0.08f, 0.00f, 0.14f, 1.22f, -0.15f, 0.04f, 0.35f, 0.30f, 0.00f)
)
