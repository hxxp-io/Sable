package com.example.sable.ui.theme

import androidx.compose.material3.Typography

/**
 * Typography for Sable. We use the Material 3 default type scale — it is defined in `sp` (so it
 * honors the user's system font-scale, UX-UI-GUIDE.md §2) and uses the platform default font, which
 * keeps the app calm and readable without bundling extra font assets (privacy: no runtime font
 * fetches, §B.4). Restrained typography is a deliberate minimalism choice (UX §6).
 */
val SableTypography: Typography = Typography()
