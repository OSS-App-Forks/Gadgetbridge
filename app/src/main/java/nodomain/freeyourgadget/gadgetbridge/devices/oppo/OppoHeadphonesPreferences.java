/*  Copyright (C) 2024 José Rebelo

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.devices.oppo;

import java.util.Locale;

import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.TouchConfigSide;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.TouchConfigType;

public class OppoHeadphonesPreferences {
    public static final String TOUCH_PREFIX = "oppo_touch__";

    public static final String HI_RES_CODEC = "pref_hi_res_codec";
    public static final String GAME_MODE = "oppo_game_mode";
    public static final String FIND_PHONE = "pref_find_phone";
    public static final String IN_EAR_DETECTION = "oppo_in_ear_detection";
    public static final String AUTO_ANSWER = "oppo_auto_answer";
    public static final String SPATIAL_AUDIO = "oppo_spatial_audio";
    public static final String DYNAMIC_BASS = "oppo_dynamic_bass";
    public static final String VOLUME_ENHANCER = "oppo_volume_enhancer";
    public static final String EQ_PRESET = "oppo_equalizer_preset";
    public static final String CUSTOM_EQ_SCREEN = "oppo_custom_equalizer";
    public static final String CUSTOM_EQ_BAND_PREFIX = "oppo_custom_equalizer_band_";

    public static final String NOISE_CONTROL_HEADER = "oppo_header_noise_control";
    public static final String ANC_SELECTOR = "noise_control_selector";
    public static final String ANC_LEVEL_SELECTOR = "noise_control_level_selector";
    public static final String ANC_LEVEL_DYNAMIC = "noise_control_level_dynamic";
    public static final String ANC_TOUCH_CYCLE_MODES = "oppo_touch_anc_cycle_modes";

    public static String getCustomEqBandKey(final int band) {
        return CUSTOM_EQ_BAND_PREFIX + band;
    }

    public static String getTouchKey(final TouchConfigSide side, final TouchConfigType type) {
        return String.format(
                Locale.ROOT,
                "%s%s__%s",
                TOUCH_PREFIX,
                side.name().toLowerCase(Locale.ROOT),
                type.name().toLowerCase(Locale.ROOT)
        );
    }
}
