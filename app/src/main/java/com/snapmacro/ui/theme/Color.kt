package com.snapmacro.ui.theme

import androidx.compose.ui.graphics.Color

// Huemint Swiss Neo-Brutalist Palette
val BrutalCanvas = Color(0xFFD3DADA)      // Concrete Mist (Light Background)
val BrutalSlate = Color(0xFFC2C9C9)       // Brushed Slate (Muted Surface / Rail)
val BrutalPaper = Color(0xFFF6F8F8)       // Crisp Paper White (Light Card Surface)
val BrutalInk = Color(0xFF17191A)         // Carbon Ink Black (Borders, Shadows, Dark Surface)
val BrutalUmber = Color(0xFF5D4B4E)       // Smoked Plum-Umber (Secondary Architectural Accent)
val BrutalRed = Color(0xFFE93A3C)         // Signal Vermilion Red (Primary Action Accent)

val BrutalRedSoft = Color(0xFFF6D6D6)     // Soft Vermilion Container
val BrutalUmberSoft = Color(0xFFE5DFDF)   // Soft Umber Container
val BrutalPositive = Color(0xFF168A5B)    // Crisp Forest Green (Connected / Deficit status)

// Dark Mode Counterparts (same Huemint DNA)
val BrutalDarkCanvas = Color(0xFF17191A)
val BrutalDarkSurface = Color(0xFF222526)
val BrutalDarkSurfaceAlt = Color(0xFF2D3133)
val BrutalDarkShadow = Color(0xFF070809)

// Semantic Macro Tokens harmonized with Huemint palette
val ProteinColor = BrutalRed
val CarbsColor = BrutalUmber
val FatColor = Color(0xFF4B5563)

// Backwards-compatible aliases used across screens
val TealPrimary = BrutalRed
val TealOnPrimary = Color(0xFFFFFFFF)
val TealContainer = BrutalRedSoft
val TealOnContainer = BrutalInk

val EmeraldSecondary = BrutalPositive
val EmeraldContainer = BrutalUmberSoft
val EmeraldOnContainer = BrutalInk

val AmberTertiary = BrutalUmber
val AmberContainer = BrutalSlate
val AmberOnContainer = BrutalInk

val LightBackground = BrutalCanvas
val LightSurface = BrutalPaper
val LightSurfaceVariant = BrutalSlate
val LightOnSurface = BrutalInk
val LightOnSurfaceVariant = BrutalUmber

val DarkBackground = BrutalDarkCanvas
val DarkSurface = BrutalDarkSurface
val DarkSurfaceVariant = BrutalDarkSurfaceAlt
val DarkOnSurface = Color(0xFFF2F5F5)
val DarkOnSurfaceVariant = BrutalSlate
