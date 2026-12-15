package com.vault.offline;

/** Design tokens: violet accent, soft neutral surfaces, hairline borders. */
final class Theme {
    private Theme() {}

    static boolean light;
    static int bg, surface, surfaceAlt, border, text, muted, accent, accentText, accentSoft, onAccent;
    static int danger, dangerSoft, warn, success;

    // 8 avatar hues: {foreground, background} for the current mode.
    static int[][] avatars;

    private static final int[][] AV_LIGHT = {
        {0xFF5B3BE0, 0xFFEFEBFF}, {0xFF0B7A8F, 0xFFE0F4F8}, {0xFF1E8449, 0xFFE3F5EA}, {0xFFB7791F, 0xFFFBF0DA},
        {0xFFC0392B, 0xFFFCE7E4}, {0xFFB0307A, 0xFFFBE6F1}, {0xFF2F6FD6, 0xFFE4EEFC}, {0xFF6B6779, 0xFFEEEDF3}};
    private static final int[][] AV_DARK = {
        {0xFFB9A8FF, 0xFF2B2548}, {0xFF6CD2E6, 0xFF173038}, {0xFF6FD39B, 0xFF16301F}, {0xFFE8BE62, 0xFF35290F},
        {0xFFFF8F80, 0xFF37191A}, {0xFFF28BC2, 0xFF371A2A}, {0xFF84B4FF, 0xFF17284A}, {0xFFB5B2C4, 0xFF2A2935}};

    static void apply(boolean isLight) {
        light = isLight;
        if (isLight) {
            bg         = 0xFFF7F6FB;
            surface    = 0xFFFFFFFF;
            surfaceAlt = 0xFFF0EEF7;
            border     = 0xFFE5E2F0;
            text       = 0xFF1B1A24;
            muted      = 0xFF6A6779;
            accent     = 0xFF6D4AFF;
            accentText = 0xFF5B3BE0;
            accentSoft = 0xFFEFEBFF;
            onAccent   = 0xFFFFFFFF;
            danger     = 0xFFD0364E;
            dangerSoft = 0xFFFDECEF;
            warn       = 0xFFB7791F;
            success    = 0xFF1E8449;
            avatars    = AV_LIGHT;
        } else {
            bg         = 0xFF14131C;
            surface    = 0xFF1E1D29;
            surfaceAlt = 0xFF282735;
            border     = 0xFF2F2E3D;
            text       = 0xFFF3F2F8;
            muted      = 0xFFA29FB5;
            accent     = 0xFF6D4AFF;
            accentText = 0xFFB9A8FF;
            accentSoft = 0xFF2B2548;
            onAccent   = 0xFFFFFFFF;
            danger     = 0xFFFF7A8C;
            dangerSoft = 0xFF33191F;
            warn       = 0xFFE8BE62;
            success    = 0xFF6FD39B;
            avatars    = AV_DARK;
        }
    }

    static int alpha(int color, int a) {
        return (a << 24) | (color & 0x00FFFFFF);
    }

    static {
        apply(false);
    }
}
