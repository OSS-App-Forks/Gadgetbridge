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

import java.util.UUID;

/**
 * Constants for the Lifesense "A5" protocol, used by the realme Watch S and other
 * Lifesense-made wearables.
 */
public final class LifesenseConstants {
    public static final UUID UUID_SERVICE_A5 = UUID.fromString("0000a500-0000-1000-8000-00805f9b34fb");
    /** Watch to phone, indications. Only used for the login request. */
    public static final UUID UUID_CHARACTERISTIC_A5_LOGIN = UUID.fromString("0000a501-0000-1000-8000-00805f9b34fb");
    /** Phone to watch, write with response. */
    public static final UUID UUID_CHARACTERISTIC_A5_WRITE = UUID.fromString("0000a502-0000-1000-8000-00805f9b34fb");
    /** Watch to phone, notifications. Everything except the login request. */
    public static final UUID UUID_CHARACTERISTIC_A5_DATA = UUID.fromString("0000a503-0000-1000-8000-00805f9b34fb");

    public static final UUID UUID_SERVICE_ANCS = UUID.fromString("0000fcc0-0000-1000-8000-00805f9b34fb");
    public static final UUID UUID_CHARACTERISTIC_ANCS_TEXT_WRITE = UUID.fromString("0000fcc6-0000-1000-8000-00805f9b34fb");
    public static final UUID UUID_CHARACTERISTIC_ANCS_TEXT_INDICATE = UUID.fromString("0000fcc7-0000-1000-8000-00805f9b34fb");
    public static final UUID UUID_CHARACTERISTIC_ANCS_TEXT_READ = UUID.fromString("0000fcc8-0000-1000-8000-00805f9b34fb");
    public static final UUID UUID_CHARACTERISTIC_ANCS_IMAGE_WRITE = UUID.fromString("0000fcc9-0000-1000-8000-00805f9b34fb");
    public static final UUID UUID_CHARACTERISTIC_ANCS_IMAGE_INDICATE = UUID.fromString("0000fcca-0000-1000-8000-00805f9b34fb");
    /** Image capabilities: {@code [flag][width:2][height:2][color][algorithm][size:4][languages:4]} */
    public static final UUID UUID_CHARACTERISTIC_ANCS_IMAGE_INFO = UUID.fromString("0000fccb-0000-1000-8000-00805f9b34fb");

    /** Command version prefix of every A5 payload. */
    public static final byte[] COMMAND_VERSION = new byte[]{(byte) 0xaa, 0x01};

    /** Packet serial used by the phone for packets it initiates. */
    public static final int SERIAL_PHONE = 0x8000;

    // Login request "bond state" (last byte of the login request)
    public static final int LOGIN_STATE_BOUND = 3;
    public static final int LOGIN_STATE_UNBOUND = 4;

    /** Auth response to an unbound watch: start pairing with a random code that the phone confirms itself. */
    public static final byte PAIR_MODE_RANDOM_CODE = 0x05;
    /** Auth response to a bound watch: login accepted. */
    public static final byte AUTH_RESULT_OK = 0x01;

    public static final byte CMD_DEVICE_INFO = 0x50;
    public static final byte CMD_DAY_STEP = 0x51;
    public static final byte CMD_PAIR_RANDOM_CODE = 0x7b;
    public static final byte CMD_PAIR_CONFIRM = (byte) 0xe3;
    public static final byte CMD_CHARGE_RECORD = (byte) 0x87;
    public static final byte CMD_UPLOAD_DONE = (byte) 0x8b;
    public static final byte CMD_DATA_QUERY = (byte) 0xf0;
    public static final byte CMD_DISTANCE_UNIT = 0x78;
    public static final byte CMD_TIME_FORMAT = 0x79;
    public static final byte CMD_HEART_RATE_DETECT = 0x76;
    /** {@code [enabled][minutes]} */
    public static final byte CMD_HEART_RATE_INTERVAL = (byte) 0xf6;
    /** {@code [00 x4][max][min][flags]}, flag bit 0: high alert, bit 1: low alert */
    public static final byte CMD_HEART_RATE_ALERT = (byte) 0xa8;
    public static final byte CMD_ALARMS = (byte) 0xa3;
    public static final byte CMD_GOAL = (byte) 0xa5;
    public static final byte CMD_WEATHER = (byte) 0xa6;
    public static final byte CMD_STATUS_CONTROL = (byte) 0xa9;
    public static final byte CMD_LANGUAGE = (byte) 0xaa;
    public static final byte CMD_CAMERA_MODE = (byte) 0xb2;
    /**
     * The SDK's quiet mode, but the Watch S uses it for waking the screen on lifting the wrist:
     * {@code [on][sh][sm][eh][em][functions:4][00:4]}. The watch's own toggle doesn't show the time window.
     * Only sent when changed, as it would override that toggle.
     */
    public static final byte CMD_LIFT_WRIST = (byte) 0xb3;
    public static final byte CMD_USER_INFO = (byte) 0xb5;
    public static final byte CMD_REMOTE_CONTROL = (byte) 0xc0;
    public static final byte CMD_MUSIC_INFO = (byte) 0xf2;
    /** Watch face list, sent by the watch after {@link #QUERY_DIAL_STYLE}: {@code [current][count][slot...]} */
    public static final byte CMD_DIAL_STYLE = (byte) 0xb7;
    /** Select the watch face: {@code [slot x6, zero padded][current]} */
    public static final byte CMD_DIAL_SELECT = (byte) 0xf7;
    /** Interval reminders: {@code [type][on][count] {19-byte item}} */
    public static final byte CMD_REMINDER = (byte) 0xfe;
    public static final byte CMD_CONFIG = (byte) 0xfb;

    // Alarm states of CMD_ALARMS
    public static final int ALARM_STATE_ENABLED = 0x01;
    public static final int ALARM_STATE_REMOVE = 0x80;

    /** Current watch face slot, and the slots the watch has (hex), as last reported by the watch */
    public static final String PREF_WATCH_FACE = "lifesense_watch_face";
    public static final String PREF_WATCH_FACE_SLOTS = "lifesense_watch_face_slots";

    /** Weekday switches of the drink water reminder, Monday first */
    public static final String[] PREF_HYDRATION_DAYS = new String[]{
            "pref_hydration_mo", "pref_hydration_tu", "pref_hydration_we", "pref_hydration_th",
            "pref_hydration_fr", "pref_hydration_sa", "pref_hydration_su",
    };

    // Types of CMD_REMINDER
    public static final byte REMINDER_DRINK_WATER = 1;
    public static final byte REMINDER_SEDENTARY = 4;

    // Items of CMD_CONFIG
    public static final byte CONFIG_TEMPERATURE_UNIT = 0x01;
    public static final byte CONFIG_TIME = 0x0b;
    public static final byte CONFIG_SPO2_MONITOR = 0x20;
    public static final byte CONFIG_PHONE_POSITION = 0x32;

    // States of CMD_STATUS_CONTROL
    public static final byte STATUS_UNBIND = 2;
    public static final byte STATUS_RESTART = 3;
    public static final byte STATUS_FACTORY_RESET = 4;
    public static final byte STATUS_FIND_DEVICE_START = 6;
    public static final byte STATUS_FIND_DEVICE_STOP = 7;
    public static final byte STATUS_FIND_PHONE_STOP = 8;

    // Commands of CMD_REMOTE_CONTROL, sent by the watch
    public static final int REMOTE_FIND_PHONE_START = 2;
    public static final int REMOTE_PLAY = 4;
    public static final int REMOTE_PAUSE = 5;
    public static final int REMOTE_PREVIOUS = 6;
    public static final int REMOTE_NEXT = 7;
    public static final int REMOTE_VOLUME_UP = 8;
    public static final int REMOTE_VOLUME_DOWN = 9;
    public static final int REMOTE_FIND_PHONE_STOP = 10;
    public static final int REMOTE_WEATHER_REQUEST = 12;

    // Data sent by the watch after a CMD_DATA_QUERY, followed by CMD_UPLOAD_DONE
    public static final byte CMD_HEART_RATE = 0x53;
    public static final byte CMD_SLEEP_REPORT = (byte) 0x82;
    public static final byte CMD_SPO2 = (byte) 0x83;
    public static final byte CMD_RESTING_HEART_RATE = (byte) 0x85;
    public static final byte CMD_STEP_RECORD_HISTORY = (byte) 0x86;
    public static final byte CMD_STEP_RECORD = (byte) 0x88;
    public static final byte CMD_HEART_RATE_RECORD = (byte) 0x89;

    // Data types of CMD_DATA_QUERY
    public static final byte QUERY_HEART_RATE = 0x01;
    public static final byte QUERY_RESTING_HEART_RATE = 0x06;
    public static final byte QUERY_STEP_RECORD_HISTORY = 0x07;
    public static final byte QUERY_STEP_RECORD = 0x08;
    public static final byte QUERY_HEART_RATE_RECORD = 0x09;
    public static final byte QUERY_CHARGE_RECORD = 0x0a;
    public static final byte QUERY_DIAL_STYLE = 0x0c;
    public static final byte QUERY_DAY_STEP = (byte) 0x82;
    public static final byte QUERY_SPO2 = (byte) 0x84;
    public static final byte QUERY_SLEEP_REPORT = (byte) 0x86;

    // Sleep stages in CMD_SLEEP_REPORT
    public static final int SLEEP_STAGE_AWAKE = 1;
    public static final int SLEEP_STAGE_LIGHT = 2;
    public static final int SLEEP_STAGE_DEEP = 3;
    public static final int SLEEP_STAGE_REM = 4;

    public static final byte ACK_OK = 0x01;

    private LifesenseConstants() {
    }
}
