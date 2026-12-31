/*  Copyright (C) 2026 Gadgetbridge contributors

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.LabeledEntry;

public enum EqualizerPreset implements LabeledEntry {
    ORIGINAL(0x00, R.string.oppo_equalizer_original),
    DEEP_BASS(0x01, R.string.oppo_equalizer_deep_bass),
    SERENADE(0x02, R.string.oppo_equalizer_serenade),
    CLEAR_BASS(0x03, R.string.sony_equalizer_clear_bass),
    // custom equalizers get their id from the earbuds
    CUSTOM(-1, R.string.custom),
    ;

    private final int code;
    private final int label;

    EqualizerPreset(final int code, @StringRes final int label) {
        this.code = code;
        this.label = label;
    }

    /**
     * Returns the preset for a fixed preset id, or null for any other id (a custom equalizer).
     */
    @Nullable
    public static EqualizerPreset fromCode(final int code) {
        for (final EqualizerPreset preset : EqualizerPreset.values()) {
            if (preset != CUSTOM && preset.code == code) {
                return preset;
            }
        }

        return null;
    }

    @Nullable
    public static EqualizerPreset fromPrefId(final String value) {
        for (final EqualizerPreset preset : EqualizerPreset.values()) {
            if (preset.name().equalsIgnoreCase(value)) {
                return preset;
            }
        }

        return null;
    }

    @Override
    @StringRes
    public int getLabel() {
        return label;
    }

    public int getCode() {
        return code;
    }

    public String getPrefId() {
        return name().toLowerCase();
    }
}
