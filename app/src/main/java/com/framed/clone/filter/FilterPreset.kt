package com.framed.clone.filter
import com.framed.clone.R
data class FilterPreset(val name: String, val lutRes: Int)
val PRESETS = listOf(
    FilterPreset("Kodachrome", R.raw.lut_kodachrome),
    FilterPreset("Portra", R.raw.lut_portra),
    FilterPreset("CineStill", R.raw.lut_cinestill),
    FilterPreset("Faded", R.raw.lut_faded),
    FilterPreset("Night", R.raw.lut_night)
)
