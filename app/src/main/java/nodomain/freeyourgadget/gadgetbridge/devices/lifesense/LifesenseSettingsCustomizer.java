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
package nodomain.freeyourgadget.gadgetbridge.devices.lifesense;

import android.os.Parcel;
import android.text.InputType;

import androidx.annotation.NonNull;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import java.util.Collections;
import java.util.Set;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsCustomizer;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsHandler;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

public class LifesenseSettingsCustomizer implements DeviceSpecificSettingsCustomizer {
    @Override
    public void onPreferenceChange(final Preference preference, final DeviceSpecificSettingsHandler handler) {
    }

    @Override
    public void customizeSettings(final DeviceSpecificSettingsHandler handler, final Prefs prefs, final String rootKey) {
        // Not known to the generic settings fragment
        for (final String key : LifesenseConstants.PREF_HYDRATION_DAYS) {
            handler.addPreferenceHandlerFor(key);
        }
        handler.addPreferenceHandlerFor(LifesenseConstants.PREF_WATCH_FACE);

        final ListPreference watchFace = handler.findPreference(LifesenseConstants.PREF_WATCH_FACE);
        if (watchFace != null) {
            final byte[] slots = GB.hexStringToByteArray(prefs.getString(LifesenseConstants.PREF_WATCH_FACE_SLOTS, "010203040506"));
            final String[] names = GBApplication.getContext().getResources().getStringArray(R.array.pref_moyoung_watch_face);
            final String[] entries = new String[slots.length];
            final String[] values = new String[slots.length];
            for (int i = 0; i < slots.length; i++) {
                final int slot = slots[i] & 0xff;
                values[i] = String.valueOf(slot);
                entries[i] = slot <= names.length ? names[slot - 1] : values[i];
            }
            watchFace.setEntries(entries);
            watchFace.setEntryValues(values);
        }

        final EditTextPreference hydrationPeriod = handler.findPreference(DeviceSettingsPreferenceConst.PREF_HYDRATION_PERIOD);
        if (hydrationPeriod != null) {
            hydrationPeriod.setOnBindEditTextListener(editText -> editText.setInputType(InputType.TYPE_CLASS_NUMBER));
        }
    }

    @Override
    public Set<String> getPreferenceKeysWithSummary() {
        return Collections.emptySet();
    }

    public static final Creator<LifesenseSettingsCustomizer> CREATOR = new Creator<LifesenseSettingsCustomizer>() {
        @Override
        public LifesenseSettingsCustomizer createFromParcel(final Parcel in) {
            return new LifesenseSettingsCustomizer();
        }

        @Override
        public LifesenseSettingsCustomizer[] newArray(final int size) {
            return new LifesenseSettingsCustomizer[size];
        }
    };

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(@NonNull final Parcel dest, final int flags) {
    }
}
