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
package nodomain.freeyourgadget.gadgetbridge.service.devices.lifesense;

import static nodomain.freeyourgadget.gadgetbridge.devices.lifesense.LifesenseConstants.*;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.content.Context;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.SettingsActivity;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventBatteryInfo;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventCallControl;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventFindPhone;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventMusicControl;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventVersionInfo;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityUser;
import nodomain.freeyourgadget.gadgetbridge.model.Alarm;
import nodomain.freeyourgadget.gadgetbridge.model.CallSpec;
import nodomain.freeyourgadget.gadgetbridge.model.DistanceUnit;
import nodomain.freeyourgadget.gadgetbridge.model.MusicSpec;
import nodomain.freeyourgadget.gadgetbridge.model.MusicStateSpec;
import nodomain.freeyourgadget.gadgetbridge.model.NotificationSpec;
import nodomain.freeyourgadget.gadgetbridge.model.TemperatureUnit;
import nodomain.freeyourgadget.gadgetbridge.model.WeatherSpec;
import nodomain.freeyourgadget.gadgetbridge.model.weather.Weather;
import nodomain.freeyourgadget.gadgetbridge.service.btle.AbstractBTLESingleDeviceSupport;
import nodomain.freeyourgadget.gadgetbridge.service.btle.GattService;
import nodomain.freeyourgadget.gadgetbridge.service.btle.TransactionBuilder;
import nodomain.freeyourgadget.gadgetbridge.util.AlarmUtils;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class LifesenseDeviceSupport extends AbstractBTLESingleDeviceSupport {
    private static final Logger LOG = LoggerFactory.getLogger(LifesenseDeviceSupport.class);

    private final A5Packet.Reassembler loginReassembler = new A5Packet.Reassembler();
    private final A5Packet.Reassembler dataReassembler = new A5Packet.Reassembler();

    /** Notification bodies, by message id, until the watch requests them. */
    private final Map<Integer, String> pendingNotificationBodies = new ConcurrentHashMap<>();
    private final MusicSpec musicSpec = new MusicSpec();
    private final MusicStateSpec musicStateSpec = new MusicStateSpec();
    private LifesenseDataSync dataSync;
    /** Image waiting for the watch to request its content. */
    private LifesenseImageCodec.Image pendingWeatherImage;
    private int pendingImageWriteSize;

    public LifesenseDeviceSupport() {
        super(LOG);
        addSupportedService(GattService.SERVICE_DEVICE_INFORMATION.uuid);
        addSupportedService(UUID_SERVICE_A5);
        addSupportedService(UUID_SERVICE_ANCS);
    }

    @Override
    public boolean useAutoConnect() {
        return true;
    }

    @Override
    public boolean clearGattCacheOnConnect() {
        // The watch never answers the Database Hash read of Android's GATT caching for bonded devices.
        // The official app also clears the cache on every connection.
        return true;
    }

    @Override
    public long getServiceDiscoveryTimeout() {
        // When the cache could not be cleared in time, the discovery stalls on the Database Hash read.
        // Drop the connection early, the next one starts without cache.
        return 6000;
    }

    @Override
    public void dispose() {
        synchronized (ConnectionMonitor) {
            if (dataSync != null) {
                dataSync.dispose();
                dataSync = null;
            }
            super.dispose();
        }
    }

    @Override
    protected TransactionBuilder initializeDevice(final TransactionBuilder builder) {
        if (dataSync != null) {
            dataSync.dispose();
        }
        dataSync = new LifesenseDataSync(getDevice(), getContext(), this::sendPacket);
        builder.setDeviceState(GBDevice.State.INITIALIZING);
        // The watch sends its login request on A501 as soon as indications get enabled.
        // The official app always resets both descriptors first, do the same.
        builder.notify(UUID_CHARACTERISTIC_A5_LOGIN, false);
        builder.notify(UUID_CHARACTERISTIC_A5_DATA, false);
        builder.notify(UUID_CHARACTERISTIC_A5_LOGIN, true);
        builder.notify(UUID_CHARACTERISTIC_A5_DATA, true);
        return builder;
    }

    @Override
    public boolean onCharacteristicChanged(final BluetoothGatt gatt,
                                           final BluetoothGattCharacteristic characteristic,
                                           final byte[] value) {
        if (super.onCharacteristicChanged(gatt, characteristic, value)) {
            return true;
        }

        if (UUID_CHARACTERISTIC_ANCS_TEXT_INDICATE.equals(characteristic.getUuid())) {
            handleAncsResponse(value);
            return true;
        }
        if (UUID_CHARACTERISTIC_ANCS_IMAGE_INDICATE.equals(characteristic.getUuid())) {
            handleImageResponse(value);
            return true;
        }

        final A5Packet.Reassembler reassembler;
        if (UUID_CHARACTERISTIC_A5_LOGIN.equals(characteristic.getUuid())) {
            reassembler = loginReassembler;
        } else if (UUID_CHARACTERISTIC_A5_DATA.equals(characteristic.getUuid())) {
            reassembler = dataReassembler;
        } else {
            LOG.info("Unhandled characteristic change {}: {}", characteristic.getUuid(), GB.hexdump(value));
            return false;
        }

        final A5Packet packet;
        try {
            packet = reassembler.add(value);
        } catch (final IllegalArgumentException e) {
            LOG.error("Failed to decode A5 frame", e);
            return true;
        }
        if (packet == null) {
            return true;
        }

        LOG.debug("Got {} on {}", packet, characteristic.getUuid());
        if (reassembler == loginReassembler) {
            handleLoginRequest(packet);
        } else {
            handlePacket(packet);
        }
        return true;
    }

    @Override
    public boolean onCharacteristicRead(final BluetoothGatt gatt,
                                        final BluetoothGattCharacteristic characteristic,
                                        final byte[] value,
                                        final int status) {
        if (super.onCharacteristicRead(gatt, characteristic, value, status)) {
            return true;
        }
        if (UUID_CHARACTERISTIC_ANCS_TEXT_READ.equals(characteristic.getUuid())) {
            handleBatteryInfo(value);
            return true;
        }
        if (UUID_CHARACTERISTIC_ANCS_IMAGE_INFO.equals(characteristic.getUuid())) {
            handleImageInfo(value);
            return true;
        }
        return false;
    }

    @Override
    public void onMtuChanged(final BluetoothGatt gatt, final int mtu, final int status) {
        super.onMtuChanged(gatt, mtu, status);
        LOG.info("MTU changed to {}, status {}", mtu, status);
    }

    private void handleLoginRequest(final A5Packet packet) {
        // The login request has no command byte: 16 byte id (md5) followed by the bond state
        final byte[] content = packet.getContent();
        final int state = content[content.length - 1] & 0xff;
        LOG.info("Login request, state={}, id={}", state, GB.hexdump(content, 0, content.length - 1));

        final TransactionBuilder builder = createTransactionBuilder("login response");
        if (state == LOGIN_STATE_UNBOUND) {
            // The watch is not bound to any phone yet. Request a random code, which we just send back,
            // and the user then confirms the pairing on the watch.
            GB.toast(getContext(), R.string.lifesense_pairing_confirm_on_watch, Toast.LENGTH_LONG, GB.INFO);
            writePacket(builder, new A5Packet(packet.getSerial(), PAIR_MODE_RANDOM_CODE, new byte[0]));
        } else {
            final ByteBuffer buf = ByteBuffer.allocate(6);
            buf.put(timeBytes());
            buf.put(timezoneByte());
            buf.put((byte) 0x02); // phone platform: Android
            writePacket(builder, new A5Packet(packet.getSerial(), AUTH_RESULT_OK, buf.array()));
            builder.notify(UUID_CHARACTERISTIC_ANCS_TEXT_INDICATE, true);
            builder.notify(UUID_CHARACTERISTIC_ANCS_IMAGE_INDICATE, true);
        }
        builder.queue();
    }

    private void handlePacket(final A5Packet packet) {
        switch (packet.getCommand()) {
            case CMD_PAIR_RANDOM_CODE:
                handlePairRandomCode(packet);
                return;
            case CMD_PAIR_CONFIRM:
                handlePairConfirm(packet);
                return;
            case CMD_DEVICE_INFO:
                handleDeviceInfo(packet);
                return;
            case CMD_REMOTE_CONTROL:
                sendAck(packet);
                handleRemoteControl(packet.getData());
                return;
        }

        if (dataSync != null && dataSync.handlePacket(packet)) {
            sendAck(packet);
            return;
        }

        LOG.warn("Unhandled A5 packet {}", packet);
        sendAck(packet);
    }

    private void handlePairRandomCode(final A5Packet packet) {
        final byte[] code = packet.getData();
        LOG.info("Pairing random code: {}", new String(code, StandardCharsets.US_ASCII));
        final byte[] response = new byte[code.length + 1];
        response[0] = 0x00; // code matches
        System.arraycopy(code, 0, response, 1, code.length);
        final TransactionBuilder builder = createTransactionBuilder("pair random code");
        writePacket(builder, new A5Packet(packet.getSerial(), CMD_PAIR_RANDOM_CODE, response));
        builder.queue();
    }

    private void handlePairConfirm(final A5Packet packet) {
        final byte[] data = packet.getData();
        final int status = data.length > 0 ? data[0] & 0xff : -1;
        LOG.info("Pairing confirmation from watch, status={}", status);
        if (status != 0) {
            GB.toast(getContext(), R.string.lifesense_pairing_rejected, Toast.LENGTH_LONG, GB.WARN);
            return;
        }

        final ActivityUser user = new ActivityUser();
        final ByteBuffer buf = ByteBuffer.allocate(15);
        buf.put((byte) 0x00); // confirmed
        buf.put(timeBytes());
        buf.put(timezoneByte());
        buf.put((byte) 0x02); // phone platform: Android
        buf.put(float11073(user.getWeightKg() * 10, -1));
        buf.put(float11073(user.getHeightCm(), -2));

        final TransactionBuilder builder = createTransactionBuilder("pair confirm");
        writePacket(builder, new A5Packet(packet.getSerial(), CMD_PAIR_CONFIRM, buf.array()));
        // The official app bonds right after pairing
        builder.bond();
        // Re-enabling the indications makes the watch send a new login request, now as bound
        builder.notify(UUID_CHARACTERISTIC_A5_LOGIN, false);
        builder.notify(UUID_CHARACTERISTIC_A5_LOGIN, true);
        builder.queue();
    }

    private void handleDeviceInfo(final A5Packet packet) {
        final byte[] data = packet.getData();
        LOG.info("Device info: {}", GB.hexdump(data));

        // mac(6), model(5), firmware(4), hardware(4), timezone(1), flag(1), [hr detect period(4) if flag == 0],
        // remaining data count(4), version string (0-terminated)
        if (data.length >= 21) {
            final String model = new String(data, 6, 5, StandardCharsets.US_ASCII);
            final String firmware = new String(data, 11, 4, StandardCharsets.US_ASCII);
            final String hardware = new String(data, 15, 4, StandardCharsets.US_ASCII);
            int pos = data[20] == 0 ? 25 : 21;
            pos += 4;
            int end = data.length;
            while (end > pos && data[end - 1] == 0) {
                end--;
            }
            final String version = pos < end ? new String(data, pos, end - pos, StandardCharsets.UTF_8) : null;
            LOG.info("Model {}, firmware {}, hardware {}, version {}", model, firmware, hardware, version);

            final GBDeviceEventVersionInfo versionInfo = new GBDeviceEventVersionInfo();
            versionInfo.fwVersion = version != null ? version : firmware;
            versionInfo.fwVersion2 = firmware;
            versionInfo.hwVersion = hardware;
            evaluateGBDeviceEvent(versionInfo);
            getDevice().setModel(model);
        }

        final TransactionBuilder builder = createTransactionBuilder("device info response");
        // The device info has to be answered with the user info
        writePacket(builder, new A5Packet(packet.getSerial(), CMD_DEVICE_INFO, encodeUserInfo()));
        builder.read(UUID_CHARACTERISTIC_ANCS_TEXT_READ);
        final boolean firstLogin = !getDevice().isInitialized();
        if (firstLogin) {
            builder.setDeviceState(GBDevice.State.INITIALIZED);
        }
        builder.queue();

        if (firstLogin) {
            sendInitialSettings();
            setBluetoothAliasIfMissing();
        }
    }

    /**
     * The watch has no GAP device name characteristic, so Android only learns the name from advertisements.
     * When bonding without a fresh scan, Android lists the watch by its address. Fix that with an alias,
     * which is allowed for devices associated with the companion device manager.
     */
    @SuppressLint("MissingPermission")
    private void setBluetoothAliasIfMissing() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        try {
            final BluetoothDevice btDevice = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(getDevice().getAddress());
            LOG.debug("Bluetooth name: {}, alias: {}", btDevice.getName(), btDevice.getAlias());
            if (btDevice.getName() == null && btDevice.getAlias() == null && getDevice().getName() != null) {
                final int status = btDevice.setAlias(getDevice().getName());
                LOG.info("Set Bluetooth alias to {}: status {}", getDevice().getName(), status);
            }
        } catch (final Exception e) {
            LOG.warn("Failed to set Bluetooth alias", e);
        }
    }

    private void sendInitialSettings() {
        final TransactionBuilder builder = createTransactionBuilder("initial settings");
        writePacket(builder, encodeTime());
        writePacket(builder, encodeUserInfoSetting());
        writePacket(builder, encodeStepGoal());
        writePacket(builder, encodeTimeFormat());
        writePacket(builder, encodeDistanceUnit());
        writePacket(builder, encodeLanguage());
        // Automatic SpO2 measurements are never recorded, so keep it off like the official app
        writePacket(builder, encodeConfigItem(CONFIG_SPO2_MONITOR, (byte) 0));
        writePacket(builder, encodeCameraMode());
        writePacket(builder, encodeTemperatureUnit());
        builder.queue();
        onSendWeather();
    }

    private void handleBatteryInfo(final byte[] value) {
        // mac(6), flags(1), then either battery percentage (flag 0x02) or voltage in mV (u16)
        if (value.length < 8) {
            LOG.warn("Battery info too short: {}", GB.hexdump(value));
            return;
        }
        final int level;
        if ((value[6] & 0x02) != 0) {
            level = value[7] & 0xff;
        } else if (value.length >= 9) {
            final int millivolts = ((value[7] & 0xff) << 8) | (value[8] & 0xff);
            // Linear 3.6 V - 4.1 V, as the official app does
            level = Math.max(0, Math.min(100, (millivolts - 3600) / 5));
        } else {
            LOG.warn("Battery info without voltage: {}", GB.hexdump(value));
            return;
        }
        LOG.debug("Battery level {}% ({})", level, GB.hexdump(value));
        final GBDeviceEventBatteryInfo batteryInfo = new GBDeviceEventBatteryInfo();
        batteryInfo.level = level;
        evaluateGBDeviceEvent(batteryInfo);
    }

    private void handleRemoteControl(final byte[] data) {
        if (data.length == 0) {
            return;
        }
        final int code = data[0] & 0xff;
        LOG.debug("Remote control command {}", code);
        if ((code & 0x80) != 0) {
            setPhoneMusicVolume(code & 0x7f);
            return;
        }
        switch (code) {
            case REMOTE_FIND_PHONE_START:
            case REMOTE_FIND_PHONE_STOP: {
                final GBDeviceEventFindPhone event = new GBDeviceEventFindPhone();
                event.event = code == REMOTE_FIND_PHONE_START ?
                        GBDeviceEventFindPhone.Event.START : GBDeviceEventFindPhone.Event.STOP;
                evaluateGBDeviceEvent(event);
                return;
            }
            case REMOTE_PLAY:
                sendMusicControl(GBDeviceEventMusicControl.Event.PLAY);
                return;
            case REMOTE_PAUSE:
                sendMusicControl(GBDeviceEventMusicControl.Event.PAUSE);
                return;
            case REMOTE_PREVIOUS:
                sendMusicControl(GBDeviceEventMusicControl.Event.PREVIOUS);
                return;
            case REMOTE_NEXT:
                sendMusicControl(GBDeviceEventMusicControl.Event.NEXT);
                return;
            case REMOTE_VOLUME_UP:
                sendMusicControl(GBDeviceEventMusicControl.Event.VOLUMEUP);
                return;
            case REMOTE_VOLUME_DOWN:
                sendMusicControl(GBDeviceEventMusicControl.Event.VOLUMEDOWN);
                return;
            case REMOTE_WEATHER_REQUEST:
                onSendWeather();
                return;
        }
        LOG.warn("Unhandled remote control command {}", code);
    }

    /** The watch sends absolute volumes, in the range of the max volume sent with the music info. */
    private void setPhoneMusicVolume(final int volume) {
        final AudioManager audioManager = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        final int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        LOG.debug("Setting music volume to {}/{}", volume, max);
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, Math.min(volume, max), 0);
    }

    @Override
    public void onSetPhoneVolume(final float volume) {
        sendMusicInfo();
    }

    private void sendMusicControl(final GBDeviceEventMusicControl.Event event) {
        final GBDeviceEventMusicControl musicControl = new GBDeviceEventMusicControl();
        musicControl.event = event;
        evaluateGBDeviceEvent(musicControl);
    }

    /** Responses on FCC7, each indication is {@code [idx][len][cmd][...]}. */
    private void handleAncsResponse(final byte[] value) {
        LOG.debug("ANCS response: {}", GB.hexdump(value));
        if (value.length < 3) {
            return;
        }
        final int cmd = value[2] & 0xff;
        switch (cmd) {
            case LifesenseAncsCodec.WATCH_CMD_CONTENT_REQUEST:
                handleNotificationContentRequest(value);
                return;
            case LifesenseAncsCodec.WATCH_CMD_CALL_CONTROL:
                handleCallControl(value);
                return;
            case LifesenseAncsCodec.WATCH_CMD_MESSAGE_STATUS:
            case LifesenseAncsCodec.WATCH_CMD_CALL_STATUS:
                LOG.debug("Notification status from watch: {}", GB.hexdump(value));
                return;
        }
        LOG.warn("Unhandled ANCS response {}", GB.hexdump(value));
    }

    /** {@code [idx][len][A1][type][msgId:4]{[attribute][maxLen:2]}*} */
    private void handleNotificationContentRequest(final byte[] value) {
        if (value.length < 8) {
            LOG.warn("Content request too short: {}", GB.hexdump(value));
            return;
        }
        // Indications are zero-padded, only parse what the length says
        final ByteBuffer buf = ByteBuffer.wrap(value, 0, Math.min(value.length, 2 + (value[1] & 0xff)));
        buf.position(3);
        final int type = buf.get() & 0xff;
        final int msgId = buf.getInt();
        final String body = pendingNotificationBodies.remove(msgId);
        if (body == null) {
            LOG.warn("Content request for unknown message {}", msgId);
        }
        final TransactionBuilder builder = createTransactionBuilder("notification content");
        while (buf.remaining() >= 3) {
            final int attribute = buf.get() & 0xff;
            final int maxLength = buf.getShort() & 0xffff;
            LOG.debug("Watch requests attribute {} of message {}, max {} bytes", attribute, msgId, maxLength);
            if (attribute != LifesenseAncsCodec.ATTRIBUTE_CONTENT) {
                continue;
            }
            for (final byte[] part : LifesenseAncsCodec.encodeMessageContent(type, msgId, attribute,
                    body != null ? body : "", maxLength)) {
                writeAncs(builder, LifesenseAncsCodec.wrap(part));
            }
        }
        builder.queue();
    }

    /** {@code [idx][len][A0][category][command]} */
    private void handleCallControl(final byte[] value) {
        if (value.length < 5) {
            return;
        }
        final int category = value[3] & 0xff;
        final int command = value[4] & 0xff;
        LOG.info("Call control from watch: {}", command);

        final TransactionBuilder builder = createTransactionBuilder("call control ack");
        writeAncs(builder, List.of(LifesenseAncsCodec.encodeCallControlAck(category)));
        builder.queue();

        final GBDeviceEventCallControl callControl = new GBDeviceEventCallControl();
        switch (command) {
            case LifesenseAncsCodec.CALL_CONTROL_ANSWER:
                callControl.event = GBDeviceEventCallControl.Event.ACCEPT;
                break;
            case LifesenseAncsCodec.CALL_CONTROL_MUTE:
                callControl.event = GBDeviceEventCallControl.Event.IGNORE;
                break;
            default:
                callControl.event = GBDeviceEventCallControl.Event.REJECT;
                break;
        }
        evaluateGBDeviceEvent(callControl);
    }

    @Override
    public void onNotification(@NonNull final NotificationSpec notificationSpec) {
        String title = StringUtils.firstNonBlank(notificationSpec.getTitle(), notificationSpec.getSender(),
                notificationSpec.getSourceName());
        if (title == null) {
            title = "";
        }
        String body = notificationSpec.getBody();
        if (StringUtils.isBlank(body)) {
            body = notificationSpec.getSubject();
        }
        final int msgId = notificationSpec.getId();
        pendingNotificationBodies.put(msgId, body != null ? body : "");

        final int appId = LifesenseAncsCodec.appId(notificationSpec.getType());
        final TransactionBuilder builder = createTransactionBuilder("notification");
        writeAncs(builder, LifesenseAncsCodec.wrap(LifesenseAncsCodec.encodeMessageTitle(appId, msgId, title)));
        builder.queue();
    }

    @Override
    public void onSetCallState(final CallSpec callSpec) {
        final TransactionBuilder builder = createTransactionBuilder("call state");
        switch (callSpec.getCommand()) {
            case CallSpec.CALL_INCOMING:
                final String caller = StringUtils.firstNonBlank(callSpec.getName(), callSpec.getNumber(), "?");
                writeAncs(builder, LifesenseAncsCodec.encodeIncomingCall(caller));
                break;
            case CallSpec.CALL_ACCEPT:
            case CallSpec.CALL_START:
            case CallSpec.CALL_REJECT:
            case CallSpec.CALL_END:
                writeAncs(builder, List.of(LifesenseAncsCodec.CALL_END));
                break;
            default:
                return;
        }
        builder.queue();
    }

    @Override
    public void onFetchRecordedData(final int dataTypes) {
        // The battery characteristic can only be read, refresh it along with the data
        final TransactionBuilder builder = createTransactionBuilder("read battery");
        builder.read(UUID_CHARACTERISTIC_ANCS_TEXT_READ);
        builder.queue();
        if (dataSync != null) {
            dataSync.start();
        }
    }

    @Override
    public void onSetTime() {
        sendPacket("set time", encodeTime());
    }

    @Override
    public void onFindPhone(final boolean start) {
        if (!start) {
            sendPacket("stop find phone", encodeStatusControl(STATUS_FIND_PHONE_STOP));
        }
    }

    @Override
    public void onFactoryReset() {
        // TODO: confirm the watch honours this
        sendPacket("factory reset", encodeStatusControl(STATUS_FACTORY_RESET));
    }

    @Override
    public void onSetAlarms(final ArrayList<? extends Alarm> alarms) {
        // [count] { [index][titleLen][title + 00][state][hh][mm][weekMask][vibMode][vibSec][str1][str2] }
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (final Alarm alarm : alarms) {
            final boolean enabled = alarm.getEnabled() && !alarm.getUnused();
            final byte[] title = (StringUtils.left(StringUtils.defaultString(alarm.getTitle()), 24) + "\0")
                    .getBytes(StandardCharsets.UTF_8);
            out.write(alarm.getPosition() + 1);
            out.write(title.length);
            out.write(title, 0, title.length);
            // Disabled alarms are removed, otherwise the watch lists all unused slots
            out.write(enabled ? ALARM_STATE_ENABLED : ALARM_STATE_REMOVE);
            out.write(alarm.getHour());
            out.write(alarm.getMinute());
            out.write(alarmWeekMask(alarm));
            out.write(0x01); // vibration mode: intermittent
            out.write(10); // vibration time in seconds
            out.write(0x00); // vibration strength 1
            out.write(0x00); // vibration strength 2
        }
        final byte[] items = out.toByteArray();
        final byte[] data = new byte[items.length + 1];
        data[0] = (byte) alarms.size();
        System.arraycopy(items, 0, data, 1, items.length);
        sendPacket("set alarms", new A5Packet(SERIAL_PHONE, CMD_ALARMS, data));
    }

    /**
     * The watch uses Mon = 0x02 ... Sun = 0x80, with 0x01 meaning every day. It ignores alarms without
     * any day, so one-time alarms repeat on the weekday of their next occurrence.
     */
    private static int alarmWeekMask(final Alarm alarm) {
        int mask = alarm.getRepetition() & Alarm.ALARM_DAILY;
        if (mask == Alarm.ALARM_DAILY) {
            return 0x01;
        }
        if (mask == 0) {
            final Calendar next = AlarmUtils.toCalendar(alarm);
            // Calendar.SUNDAY = 1, Calendar.MONDAY = 2 ...
            mask = 1 << ((next.get(Calendar.DAY_OF_WEEK) + 5) % 7);
        }
        // Gadgetbridge uses Mon = 0x01 ... Sun = 0x40
        return mask << 1;
    }

    @Override
    public void onSendWeather() {
        final WeatherSpec weather = Weather.getWeatherSpec();
        if (weather == null) {
            LOG.warn("No weather to send");
            return;
        }
        // [updateUtc:4][days] { [type][max][min][aqi:2] }
        final ByteBuffer buf = ByteBuffer.allocate(5 + 3 * 5);
        buf.putInt(weather.getTimestamp());
        buf.put((byte) 3);
        // Without sunrise and sunset, WeatherSpec would treat it as polar night
        final boolean night = weather.getSunRise() != 0 && weather.getSunSet() != 0 && weather.isCurrentTimeNight();
        putWeatherDay(buf, weatherType(weather.getCurrentConditionCode(), night), weather.getTodayMaxTemp(), weather.getTodayMinTemp());
        for (int i = 0; i < 2; i++) {
            if (i < weather.getForecasts().size()) {
                final WeatherSpec.Daily day = weather.getForecasts().get(i);
                putWeatherDay(buf, weatherType(day.getConditionCode(), false), day.getMaxTemp(), day.getMinTemp());
            } else {
                buf.put((byte) 0xff).put((byte) 0).put((byte) 0).putShort((short) 0);
            }
        }
        sendPacket("weather", new A5Packet(SERIAL_PHONE, CMD_WEATHER, buf.array()));
        sendWeatherCity(weather.getLocation(), getMTU() - 3);
    }

    /** The watch only shows the city of the weather as an image. */
    private void sendWeatherCity(final String city, final int writeSize) {
        if (StringUtils.isBlank(city)) {
            return;
        }
        final LifesenseImageCodec.Image image = LifesenseImageCodec.renderWeatherText(city);
        if (image == null) {
            return;
        }
        LOG.debug("Sending weather city {} as {}x{} image, {} bytes per write", city, image.width, image.height, writeSize);
        pendingWeatherImage = image;
        pendingImageWriteSize = writeSize;
        final TransactionBuilder builder = createTransactionBuilder("weather city summary");
        writeImage(builder, LifesenseImageCodec.encodeWeatherSummary(image), writeSize);
        builder.queue();
    }

    /** {@code [flag][width:2][height:2][color][algorithm][size:4][languages:4]} */
    private void handleImageInfo(final byte[] value) {
        if (value.length < 11) {
            LOG.warn("Image info too short: {}", GB.hexdump(value));
            return;
        }
        final ByteBuffer buf = ByteBuffer.wrap(value);
        LOG.info("Image info: flag={} width={} height={} color={} algorithm={} size={} languages={} ({})",
                buf.get() & 0xff, buf.getShort() & 0xffff, buf.getShort() & 0xffff, buf.get() & 0xff, buf.get() & 0xff,
                buf.getInt(), buf.remaining() >= 4 ? Integer.toHexString(buf.getInt()) : "-", GB.hexdump(value));
    }

    /** {@code [idx][len:2][cmd][image content][status]}, status 2: unsupported */
    private void handleImageResponse(final byte[] value) {
        LOG.debug("Image response: {}", GB.hexdump(value));
        if (value.length < 6) {
            return;
        }
        final int cmd = value[3] & 0x7f;
        final int status = value[5] & 0xff;
        if (cmd != LifesenseImageCodec.IMAGE_CMD_WEATHER || pendingWeatherImage == null) {
            return;
        }
        final LifesenseImageCodec.Image image = pendingWeatherImage;
        pendingWeatherImage = null;
        if (status == 2) {
            LOG.warn("Watch does not support the weather city image");
            return;
        }
        final TransactionBuilder builder = createTransactionBuilder("weather city image");
        writeImage(builder, LifesenseImageCodec.encodeContent(LifesenseImageCodec.IMAGE_CMD_WEATHER, image), pendingImageWriteSize);
        builder.queue();
    }

    private void writeImage(final TransactionBuilder builder, final byte[] message, final int writeSize) {
        for (final byte[] write : LifesenseImageCodec.wrap(message, writeSize)) {
            builder.write(UUID_CHARACTERISTIC_ANCS_IMAGE_WRITE, write);
        }
    }

    private static void putWeatherDay(final ByteBuffer buf, final int type, final int maxKelvin, final int minKelvin) {
        buf.put((byte) type);
        buf.put((byte) (maxKelvin - 273));
        buf.put((byte) (minKelvin - 273));
        buf.putShort((short) 0); // air quality index
    }

    /** The watch has night icons for clear, fine cloudy and mostly cloudy. */
    static int weatherType(final int code, final boolean night) {
        final int type = weatherType(code);
        if (night && (type == 0 || type == 3 || type == 5)) {
            return type + 1;
        }
        return type;
    }

    /** Maps OpenWeatherMap condition codes to the weather types of the watch. */
    static int weatherType(final int code) {
        if (code >= 200 && code < 300) return 9; // thunder shower
        if (code >= 300 && code < 400) return 11; // light rain
        switch (code) {
            case 500: return 11;
            case 501: return 12;
            case 502: return 13;
            case 503: return 14;
            case 504: return 15;
            case 511: return 17; // rain and ice
            case 600: return 20;
            case 601: return 21;
            case 602: return 22;
            case 611: case 612: case 613: case 615: case 616: return 18; // rain and snow
            case 620: case 621: case 622: return 19; // snow shower
            case 701: case 741: return 28; // fog
            case 711: case 721: return 29; // haze
            case 731: case 761: case 762: return 24; // dust
            case 751: return 25; // sand
            case 771: return 31; // high wind
            case 781: return 34; // tornado
            case 800: return 0; // sunny (day), +1 for night
            case 801: return 3; // fine cloudy (day), +1 for night
            case 802: case 803: return 5; // mostly cloudy (day), +1 for night
            case 804: return 7; // overcast
        }
        if (code >= 500 && code < 600) return 8; // shower
        return 0xff;
    }

    @Override
    public void onSetMusicInfo(@NonNull final MusicSpec spec) {
        musicSpec.setArtist(spec.getArtist());
        musicSpec.setAlbum(spec.getAlbum());
        musicSpec.setTrack(spec.getTrack());
        musicSpec.setDuration(spec.getDuration());
        sendMusicInfo();
    }

    @Override
    public void onSetMusicState(@NonNull final MusicStateSpec spec) {
        musicStateSpec.setState(spec.getState());
        musicStateSpec.setPosition(spec.getPosition());
        sendMusicInfo();
    }

    private void sendMusicInfo() {
        // [playState][volume][playTime:2][songTime:2][favorite][nameLen][name][artistLen][artist][albumLen][album]
        // [songNameType][maxVolume][00][00]
        final byte playState;
        if (StringUtils.isEmpty(musicSpec.getTrack())) {
            playState = 0;
        } else if (musicStateSpec.getState() == MusicStateSpec.STATE_PLAYING) {
            playState = 2;
        } else {
            playState = 3;
        }
        final byte[] name = LifesenseAncsCodec.truncateUtf8(musicSpec.getTrack(), 90);
        final byte[] artist = LifesenseAncsCodec.truncateUtf8(StringUtils.defaultIfEmpty(musicSpec.getArtist(), "N"), 60);
        final byte[] album = LifesenseAncsCodec.truncateUtf8(StringUtils.defaultIfEmpty(musicSpec.getAlbum(), "N"), 60);
        final ByteBuffer buf = ByteBuffer.allocate(14 + name.length + artist.length + album.length);
        final AudioManager audioManager = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        final int volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        final int maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        buf.put(playState);
        buf.put((byte) volume);
        buf.putShort((short) Math.max(0, musicStateSpec.getPosition()));
        buf.putShort((short) Math.max(0, musicSpec.getDuration()));
        buf.put((byte) 0); // favorite
        buf.put((byte) name.length).put(name);
        buf.put((byte) artist.length).put(artist);
        buf.put((byte) album.length).put(album);
        buf.put((byte) 0); // name is text, not an image
        buf.put((byte) maxVolume);
        buf.put((byte) 0).put((byte) 0);
        sendPacket("music info", new A5Packet(SERIAL_PHONE, CMD_MUSIC_INFO, buf.array()));
    }

    @Override
    public void onSendConfiguration(@NonNull final String config) {
        final A5Packet packet;
        switch (config) {
            case DeviceSettingsPreferenceConst.PREF_TIMEFORMAT:
                packet = encodeTimeFormat();
                break;
            case DeviceSettingsPreferenceConst.PREF_LANGUAGE:
                packet = encodeLanguage();
                break;
            case DeviceSettingsPreferenceConst.PREF_CAMERA_REMOTE:
                packet = encodeCameraMode();
                break;
            case SettingsActivity.PREF_UNIT_TEMPERATURE:
                packet = encodeTemperatureUnit();
                break;
            case SettingsActivity.PREF_UNIT_DISTANCE:
                packet = encodeDistanceUnit();
                break;
            case ActivityUser.PREF_USER_STEPS_GOAL:
                packet = encodeStepGoal();
                break;
            case ActivityUser.PREF_USER_WEIGHT_KG:
            case ActivityUser.PREF_USER_HEIGHT_CM:
            case ActivityUser.PREF_USER_DATE_OF_BIRTH:
            case ActivityUser.PREF_USER_GENDER:
                packet = encodeUserInfoSetting();
                break;
            default:
                LOG.warn("Unsupported config {}", config);
                return;
        }
        sendPacket("config " + config, packet);
    }

    /**
     * Development helper, depending on the option: send a raw A5 command given as hex "cmd data..." ("hex"),
     * bond ("bond"), clear the GATT cache ("refresh"), send a weather city image ("city", with an optional
     * write size "chunk"), read the image capabilities ("imginfo") or request an MTU ("mtu").
     */
    @Override
    public void onTestNewFunction(@Nullable final Bundle options) {
        if (options == null) {
            LOG.warn("onTestNewFunction: no options");
            return;
        }
        if (options.containsKey("city")) {
            final int writeSize = options.containsKey("chunk") ? Integer.parseInt(options.getString("chunk")) : getMTU() - 3;
            sendWeatherCity(options.getString("city"), writeSize);
            return;
        }
        final TransactionBuilder builder = createTransactionBuilder("test new function");
        if (options.containsKey("hex")) {
            final byte[] bytes = GB.hexStringToByteArray(options.getString("hex").replace(" ", ""));
            writePacket(builder, new A5Packet(SERIAL_PHONE, bytes[0], Arrays.copyOfRange(bytes, 1, bytes.length)));
        } else if (options.containsKey("bond")) {
            builder.bond();
        } else if (options.containsKey("refresh")) {
            builder.run(gatt -> {
                try {
                    LOG.info("refresh returned {}", gatt.getClass().getMethod("refresh").invoke(gatt));
                } catch (final Exception e) {
                    LOG.warn("refresh failed", e);
                }
                return true;
            });
        } else if (options.containsKey("imginfo")) {
            builder.read(UUID_CHARACTERISTIC_ANCS_IMAGE_INFO);
        } else if (options.containsKey("mtu")) {
            builder.requestMtu(Integer.parseInt(options.getString("mtu")));
        } else {
            LOG.warn("onTestNewFunction: unknown options {}", options.keySet());
            return;
        }
        builder.queue();
    }

    private A5Packet encodeTime() {
        final ByteBuffer buf = ByteBuffer.allocate(9);
        buf.put((byte) 1); // item count
        buf.put(CONFIG_TIME);
        buf.put((byte) 5);
        buf.put(timeBytes());
        buf.put(timezoneByte());
        return new A5Packet(SERIAL_PHONE, CMD_CONFIG, buf.array());
    }

    private static A5Packet encodeConfigItem(final byte item, final byte value) {
        return new A5Packet(SERIAL_PHONE, CMD_CONFIG, new byte[]{1, item, 1, value});
    }

    private static A5Packet encodeStatusControl(final byte state) {
        return new A5Packet(SERIAL_PHONE, CMD_STATUS_CONTROL, new byte[]{0, 0, 0, 0, state});
    }

    private A5Packet encodeUserInfoSetting() {
        final ActivityUser user = new ActivityUser();
        final ByteBuffer buf = ByteBuffer.allocate(10);
        buf.put((byte) user.getAge());
        buf.put((byte) (user.getGender() == ActivityUser.GENDER_MALE ? 1 : 0));
        buf.put(float11073(user.getWeightKg() * 10, -1));
        buf.put(float11073(user.getHeightCm(), -2));
        return new A5Packet(SERIAL_PHONE, CMD_USER_INFO, buf.array());
    }

    private A5Packet encodeStepGoal() {
        final ByteBuffer buf = ByteBuffer.allocate(6);
        buf.put((byte) 1); // enabled
        buf.put((byte) 1); // goal type: steps
        buf.putInt(new ActivityUser().getStepsGoal());
        return new A5Packet(SERIAL_PHONE, CMD_GOAL, buf.array());
    }

    private A5Packet encodeTimeFormat() {
        final boolean is12h = DeviceSettingsPreferenceConst.PREF_TIMEFORMAT_12H.equals(getDevicePrefs().getTimeFormat());
        return new A5Packet(SERIAL_PHONE, CMD_TIME_FORMAT, new byte[]{(byte) (is12h ? 1 : 0)});
    }

    private A5Packet encodeTemperatureUnit() {
        final boolean fahrenheit = GBApplication.getPrefs().getTemperatureUnit() == TemperatureUnit.FAHRENHEIT;
        return encodeConfigItem(CONFIG_TEMPERATURE_UNIT, (byte) (fahrenheit ? 1 : 0));
    }

    private A5Packet encodeDistanceUnit() {
        final boolean imperial = GBApplication.getPrefs().getDistanceUnit() == DistanceUnit.IMPERIAL;
        return new A5Packet(SERIAL_PHONE, CMD_DISTANCE_UNIT, new byte[]{(byte) (imperial ? 1 : 0)});
    }

    private A5Packet encodeLanguage() {
        String language = getDevicePrefs().getString(DeviceSettingsPreferenceConst.PREF_LANGUAGE, "auto");
        if (language == null || "auto".equals(language)) {
            language = Locale.getDefault().getLanguage();
        }
        language = StringUtils.substringBefore(language, "_").toLowerCase(Locale.ROOT);
        final byte[] code = language.getBytes(StandardCharsets.US_ASCII);
        final byte[] data = new byte[code.length + 5];
        System.arraycopy(code, 0, data, 0, code.length);
        return new A5Packet(SERIAL_PHONE, CMD_LANGUAGE, data);
    }

    /**
     * In camera mode, the shutter of the watch sends volume down over its HID service (needs the bond),
     * which camera apps use to take a picture.
     */
    private A5Packet encodeCameraMode() {
        final boolean enabled = getDevicePrefs().getBoolean(DeviceSettingsPreferenceConst.PREF_CAMERA_REMOTE, false);
        // [enabled][refresh = 1][reserved:4]
        return new A5Packet(SERIAL_PHONE, CMD_CAMERA_MODE, new byte[]{(byte) (enabled ? 1 : 0), 1, 0, 0, 0, 0});
    }

    private byte[] encodeUserInfo() {
        final ActivityUser user = new ActivityUser();
        final ByteBuffer buf = ByteBuffer.allocate(27);
        buf.put(timeBytes());
        buf.put(float11073(user.getWeightKg() * 10, -1));
        buf.put(float11073(user.getHeightCm(), -2));
        buf.put((byte) 0x01); // goal type: steps
        buf.putInt(user.getStepsGoal() * 7); // weekly goal
        buf.put(new byte[4]);
        buf.put((byte) 0x00); // do not clear data
        buf.put((byte) 0x00); // heart rate detection off
        buf.put(new byte[]{8, 0, 22, 0}); // heart rate detection period, as sent by the official app
        return buf.array();
    }

    private void sendAck(final A5Packet packet) {
        sendPacket("ack " + String.format("%02x", packet.getCommand()),
                new A5Packet(packet.getSerial(), packet.getCommand(), new byte[]{ACK_OK}));
    }

    private void sendPacket(final String taskName, final A5Packet packet) {
        final TransactionBuilder builder = createTransactionBuilder(taskName);
        writePacket(builder, packet);
        builder.queue();
    }

    private void writePacket(final TransactionBuilder builder, final A5Packet packet) {
        LOG.debug("Sending {}", packet);
        for (final byte[] frame : packet.encode()) {
            builder.write(UUID_CHARACTERISTIC_A5_WRITE, frame);
        }
    }

    private void writeAncs(final TransactionBuilder builder, final List<byte[]> writes) {
        for (final byte[] write : writes) {
            LOG.debug("Sending ANCS {}", GB.hexdump(write));
            builder.write(UUID_CHARACTERISTIC_ANCS_TEXT_WRITE, write);
        }
    }

    private static byte[] timeBytes() {
        return ByteBuffer.allocate(4).putInt((int) (System.currentTimeMillis() / 1000)).array();
    }

    /** Timezone in 15 minute steps, offset by 48. */
    private static byte timezoneByte() {
        final int offsetMinutes = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000;
        return (byte) (offsetMinutes / 15 + 48);
    }

    /** IEEE 11073 32-bit FLOAT: signed 8 bit exponent, 24 bit mantissa. */
    private static byte[] float11073(final int mantissa, final int exponent) {
        return new byte[]{(byte) exponent, (byte) (mantissa >> 16), (byte) (mantissa >> 8), (byte) mantissa};
    }
}
