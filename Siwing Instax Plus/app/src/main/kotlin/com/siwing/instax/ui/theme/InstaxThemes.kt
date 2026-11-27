package com.siwing.instax.ui.theme

import androidx.compose.ui.graphics.Color
import com.siwing.instax.data.InstaxBodyColor

data class InstaxCameraPalette(
    val bodyColor: InstaxBodyColor,
    val isLightChassis: Boolean,
    val chassisTop: Color,
    val chassisBase: Color,
    val chassisBottom: Color,
    val controlSurface: Color,
    val controlBorder: Color,
    val lensRingOuter: Color,
    val lensRingBevel: Color,
    val lensRingInner: Color,
    val shutterBezel: Color,
    val shutterPlunger: Color,
    val onChassisText: Color,
    val onChassisSecondary: Color,
    val pillActiveBg: Color,
    val pillActiveText: Color,
    val swatchColor: Color
)

object InstaxPalettes {
    fun forBodyColor(color: InstaxBodyColor): InstaxCameraPalette = when (color) {
        InstaxBodyColor.CREAM_WHITE -> InstaxCameraPalette(
            bodyColor = color,
            isLightChassis = true,
            chassisTop = Color(0xFFF9F4EA),
            chassisBase = Color(0xFFEEE6D7),
            chassisBottom = Color(0xFFDAD0BE),
            controlSurface = Color(0xFFE3DAC9),
            controlBorder = Color(0xFFC5BA9F),
            lensRingOuter = Color(0xFFD7CFC0),
            lensRingBevel = Color(0xFFFDFBF7),
            lensRingInner = Color(0xFF272421),
            shutterBezel = Color(0xFFC8C0B0),
            shutterPlunger = Color(0xFFFDF9F0),
            onChassisText = Color(0xFF25221E),
            onChassisSecondary = Color(0xFF635C50),
            pillActiveBg = Color(0xFF25221E),
            pillActiveText = Color(0xFFF8F4EC),
            swatchColor = Color(0xFFF0E8D9)
        )

        InstaxBodyColor.CLASSIC_BLACK -> InstaxCameraPalette(
            bodyColor = color,
            isLightChassis = false,
            chassisTop = Color(0xFF2B2926),
            chassisBase = Color(0xFF1D1C1A),
            chassisBottom = Color(0xFF121110),
            controlSurface = Color(0xFF292724),
            controlBorder = Color(0xFF47433C),
            lensRingOuter = Color(0xFFC8C2B6),
            lensRingBevel = Color(0xFF7D786F),
            lensRingInner = Color(0xFF141312),
            shutterBezel = Color(0xFFBDB7AA),
            shutterPlunger = Color(0xFFF1ECE1),
            onChassisText = Color(0xFFF3EFE6),
            onChassisSecondary = Color(0xFFA7A094),
            pillActiveBg = Color(0xFFF1ECE1),
            pillActiveText = Color(0xFF1A1917),
            swatchColor = Color(0xFF272523)
        )

        InstaxBodyColor.MINT_GREEN -> InstaxCameraPalette(
            bodyColor = color,
            isLightChassis = true,
            chassisTop = Color(0xFFD6EFE4),
            chassisBase = Color(0xFFBDE0D2),
            chassisBottom = Color(0xFF9AC4B3),
            controlSurface = Color(0xFFAAD2C2),
            controlBorder = Color(0xFF83B19F),
            lensRingOuter = Color(0xFFF4F1E9),
            lensRingBevel = Color(0xFFFFFFFF),
            lensRingInner = Color(0xFF232B28),
            shutterBezel = Color(0xFFEAE5DA),
            shutterPlunger = Color(0xFFFFFFFF),
            onChassisText = Color(0xFF1C2D27),
            onChassisSecondary = Color(0xFF456258),
            pillActiveBg = Color(0xFF1C2D27),
            pillActiveText = Color(0xFFF2FBF7),
            swatchColor = Color(0xFFBDE0D2)
        )

        InstaxBodyColor.BLOSSOM_PINK -> InstaxCameraPalette(
            bodyColor = color,
            isLightChassis = true,
            chassisTop = Color(0xFFFBE2E6),
            chassisBase = Color(0xFFF1CBD2),
            chassisBottom = Color(0xFFD7A5AF),
            controlSurface = Color(0xFFE6B9C2),
            controlBorder = Color(0xFFC4909B),
            lensRingOuter = Color(0xFFF7F2EA),
            lensRingBevel = Color(0xFFFFFFFF),
            lensRingInner = Color(0xFF2D2326),
            shutterBezel = Color(0xFFEDE6DE),
            shutterPlunger = Color(0xFFFFFFFF),
            onChassisText = Color(0xFF342025),
            onChassisSecondary = Color(0xFF6B4951),
            pillActiveBg = Color(0xFF342025),
            pillActiveText = Color(0xFFFFF5F7),
            swatchColor = Color(0xFFF1CBD2)
        )

        InstaxBodyColor.SAGE_OLIVE -> InstaxCameraPalette(
            bodyColor = color,
            isLightChassis = false,
            chassisTop = Color(0xFF718269),
            chassisBase = Color(0xFF5A6953),
            chassisBottom = Color(0xFF414E3B),
            controlSurface = Color(0xFF4D5B47),
            controlBorder = Color(0xFF394534),
            lensRingOuter = Color(0xFF2B3128),
            lensRingBevel = Color(0xFF8B9982),
            lensRingInner = Color(0xFF171A16),
            shutterBezel = Color(0xFFD5D1C5),
            shutterPlunger = Color(0xFFF5F2EA),
            onChassisText = Color(0xFFF4F1E8),
            onChassisSecondary = Color(0xFFD0D8C9),
            pillActiveBg = Color(0xFFF4F1E8),
            pillActiveText = Color(0xFF242B20),
            swatchColor = Color(0xFF5A6953)
        )
    }
}
