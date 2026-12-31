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
package nodomain.freeyourgadget.gadgetbridge.devices.realme;

import android.util.Pair;

import androidx.annotation.NonNull;

import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.devices.oppo.OppoHeadphonesCoordinator;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.AncConfigValue;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.EarbudsStatusSide;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.EarbudsStatusValue;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.EqualizerPreset;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.SubscriptionType;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.TouchConfigSide;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.TouchConfigType;
import nodomain.freeyourgadget.gadgetbridge.service.devices.oppo.commands.TouchConfigValue;


public class RealmeBudsAir5ProCoordinator extends OppoHeadphonesCoordinator {

    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("realme Buds Air 5 Pro", Pattern.LITERAL);
    }

    @Override
    public String getManufacturer() {
        return "Realme";
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_realme_buds_air_5_pro;
    }

    @Override
    public ByteOrder multipointMacOrder(@NonNull final GBDevice device) {
        return ByteOrder.LITTLE_ENDIAN;
    }

    @Override
    public boolean canApplyAncMode(
        @NonNull final GBDevice device,
        @NonNull final Map<EarbudsStatusSide, ? extends EarbudsStatusValue> map,
        @NonNull final AncConfigValue mode
    ) {
        // the earbuds ignore noise control while they are in the case
        return map.isEmpty() || map.values().stream().anyMatch(value -> value != EarbudsStatusValue.IN_CASE);
    }

    @Override
    public boolean supportsFindDevice(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsHiResCodec(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean ldacReconnects(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsMultipoint(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsGameMode(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsAnc(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsAncLevel(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsInEarDetection(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsAutoAnswer(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsSpatialAudio(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsDynamicBass(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsVolumeEnhancer(@NonNull final GBDevice device) {
        return true;
    }

    @Override
    public boolean supportsSubscription(@NonNull final GBDevice device, @NonNull final SubscriptionType type) {
        // the earbuds never answer the subscription, and push battery and wear status anyway
        return false;
    }

    @NonNull
    @Override
    public List<EqualizerPreset> equalizerPresets(@NonNull final GBDevice device) {
        return Arrays.asList(
                EqualizerPreset.ORIGINAL,
                EqualizerPreset.DEEP_BASS,
                EqualizerPreset.SERENADE,
                EqualizerPreset.CLEAR_BASS
        );
    }

    @NonNull
    @Override
    public List<Pair<Integer, Integer>> customEqualizerBands(@NonNull final GBDevice device) {
        return Arrays.asList(
                Pair.create(100, R.string.oppo_equalizer_band_100),
                Pair.create(170, R.string.oppo_equalizer_band_170),
                Pair.create(400, R.string.oppo_equalizer_band_400),
                Pair.create(4300, R.string.oppo_equalizer_band_4300),
                Pair.create(9500, R.string.oppo_equalizer_band_9500),
                Pair.create(12000, R.string.oppo_equalizer_band_12000)
        );
    }

    @Override
    protected Map<Pair<TouchConfigSide, TouchConfigType>, List<TouchConfigValue>> getTouchOptions() {
        return new LinkedHashMap<>() {{
            final List<TouchConfigValue> options = Arrays.asList(
                    TouchConfigValue.OFF,
                    TouchConfigValue.PLAY_PAUSE,
                    TouchConfigValue.PREVIOUS,
                    TouchConfigValue.NEXT,
                    TouchConfigValue.VOLUME_UP,
                    TouchConfigValue.VOLUME_DOWN,
                    TouchConfigValue.VOICE_ASSISTANT_REALME
            );
            final List<TouchConfigValue> holdOptions = Arrays.asList(
                    TouchConfigValue.OFF,
                    TouchConfigValue.NOISE_CONTROL,
                    TouchConfigValue.VOICE_ASSISTANT_REALME,
                    TouchConfigValue.GAME_MODE
            );
            put(Pair.create(TouchConfigSide.LEFT, TouchConfigType.TAP_2), options);
            put(Pair.create(TouchConfigSide.LEFT, TouchConfigType.TAP_3), options);
            put(Pair.create(TouchConfigSide.LEFT, TouchConfigType.HOLD), holdOptions);
            put(Pair.create(TouchConfigSide.RIGHT, TouchConfigType.TAP_2), options);
            put(Pair.create(TouchConfigSide.RIGHT, TouchConfigType.TAP_3), options);
            put(Pair.create(TouchConfigSide.RIGHT, TouchConfigType.HOLD), holdOptions);
            put(Pair.create(TouchConfigSide.BOTH, TouchConfigType.HOLD), Arrays.asList(
                    TouchConfigValue.OFF,
                    TouchConfigValue.GAME_MODE
            ));
        }};
    }
}