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
package nodomain.freeyourgadget.gadgetbridge.devices.cmfwatchpro;

import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.capabilities.widgets.WidgetLayout;
import nodomain.freeyourgadget.gadgetbridge.capabilities.widgets.WidgetManager;
import nodomain.freeyourgadget.gadgetbridge.capabilities.widgets.WidgetPart;
import nodomain.freeyourgadget.gadgetbridge.capabilities.widgets.WidgetPartSubtype;
import nodomain.freeyourgadget.gadgetbridge.capabilities.widgets.WidgetScreen;
import nodomain.freeyourgadget.gadgetbridge.capabilities.widgets.WidgetType;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.cmfwatchpro.CmfActivityType;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

/**
 * Widget pages of the CMF Watch Pro 2. Each page has two rows, each holding either one wide
 * widget or two small ones. The watch reports and receives the pages as a list of entries
 * (u8 component id, u8 component type), a wide widget being a single entry and an empty small
 * slot being 0/0. The pages are kept in the device preferences as the watch last reported them.
 */
public class CmfWidgetManager implements WidgetManager {
    private static final Logger LOG = LoggerFactory.getLogger(CmfWidgetManager.class);

    public static final String PREF_WIDGET_PAGES = "cmf_widget_pages";

    private static final String EMPTY_ID = "0:0";

    private final GBDevice device;

    public CmfWidgetManager(final GBDevice device) {
        this.device = device;
    }

    @Override
    public List<WidgetLayout> getSupportedWidgetLayouts() {
        return Arrays.asList(
                WidgetLayout.TOP_1_BOT_2,
                WidgetLayout.TWO_WIDE,
                WidgetLayout.TOP_2_BOT_WIDE,
                WidgetLayout.TOP_2_BOT_2,
                WidgetLayout.TWO
        );
    }

    @Override
    public List<WidgetPart> getSupportedWidgetParts(final WidgetType targetWidgetType) {
        final List<WidgetPart> parts = new ArrayList<>();
        if (targetWidgetType == WidgetType.SMALL) {
            parts.add(toPart(0, 0));
        }
        for (final CmfWidgets.Widget widget : CmfWidgets.WIDGETS) {
            if (widget.type == targetWidgetType) {
                parts.add(toPart(widget.id, 0));
            }
        }
        return parts;
    }

    private static WidgetPart toPart(final int id, final int typeByte) {
        final CmfWidgets.Widget widget = CmfWidgets.find(id);
        if (id == 0) {
            return new WidgetPart("0", GBApplication.getContext().getString(R.string.widget_empty), WidgetType.SMALL);
        }
        if (widget == null) {
            // Unknown widget - keep it as is
            return new WidgetPart(id + ":" + typeByte, "Widget " + id, WidgetType.SMALL);
        }
        final WidgetPart part = new WidgetPart(String.valueOf(id), widget.name, widget.type);
        if (widget.sport) {
            // The second byte is the sport
            final List<WidgetPartSubtype> sports = getSports();
            part.getSupportedSubtypes().addAll(sports);
            for (final WidgetPartSubtype sport : sports) {
                if (sport.getId().equals(String.valueOf(typeByte))) {
                    part.setSubtype(sport);
                }
            }
        }
        return part;
    }

    private static List<WidgetPartSubtype> getSports() {
        final List<WidgetPartSubtype> sports = new ArrayList<>();
        for (final CmfActivityType type : CmfActivityType.values()) {
            sports.add(new WidgetPartSubtype(String.valueOf(type.getCode() & 0xff), type.getActivityKind().getLabel(GBApplication.getContext())));
        }
        sports.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return sports;
    }

    /**
     * @return "id:type" page entry for a part
     */
    private static String toKey(@Nullable final WidgetPart part) {
        if (part == null || part.getId() == null) {
            return EMPTY_ID;
        }
        if (part.getId().contains(":")) {
            return part.getId();
        }
        final CmfWidgets.Widget widget = CmfWidgets.find(Integer.parseInt(part.getId()));
        int typeByte = 0;
        if (widget != null && widget.sport) {
            typeByte = part.getSubtype() != null
                    ? Integer.parseInt(part.getSubtype().getId())
                    : CmfActivityType.OUTDOOR_RUNNING.getCode() & 0xff;
        }
        return part.getId() + ":" + typeByte;
    }

    @Override
    public List<WidgetScreen> getWidgetScreens() {
        final List<WidgetScreen> screens = new ArrayList<>();
        final List<List<String>> pages = getPages();
        for (int i = 0; i < pages.size(); i++) {
            final List<WidgetPart> parts = new ArrayList<>();
            final List<WidgetType> types = new ArrayList<>();
            for (final String key : pages.get(i)) {
                final String[] idType = key.split(":");
                final WidgetPart part = toPart(Integer.parseInt(idType[0]), Integer.parseInt(idType[1]));
                types.add(part.getType());
                parts.add(part);
            }
            final WidgetLayout layout = layoutFor(types);
            if (layout == null) {
                LOG.warn("Unknown widget page layout {}", pages.get(i));
                continue;
            }
            // Screen ids are 1-based page numbers
            screens.add(new WidgetScreen(String.valueOf(i + 1), layout, parts));
        }
        return screens;
    }

    @Override
    public GBDevice getDevice() {
        return device;
    }

    @Override
    public int getMinScreens() {
        return 1;
    }

    @Override
    public int getMaxScreens() {
        // The watch shipped with 4 pages; more were not tested
        return 4;
    }

    @Override
    public void saveScreen(final WidgetScreen widgetScreen) {
        final List<List<String>> pages = getPages();
        final List<String> page = new ArrayList<>();
        for (final WidgetPart part : widgetScreen.getParts()) {
            page.add(toKey(part));
        }

        if (widgetScreen.getId() == null) {
            pages.add(page);
        } else {
            final int index = Integer.parseInt(widgetScreen.getId()) - 1;
            if (index < pages.size()) {
                pages.set(index, page);
            } else {
                pages.add(page);
            }
        }
        setPages(pages);
    }

    @Override
    public void deleteScreen(final WidgetScreen widgetScreen) {
        if (widgetScreen.getId() == null) {
            return;
        }
        final List<List<String>> pages = getPages();
        final int index = Integer.parseInt(widgetScreen.getId()) - 1;
        if (index < pages.size()) {
            pages.remove(index);
            setPages(pages);
        }
    }

    @Override
    public void sendToDevice() {
        GBApplication.deviceService(getDevice()).onSendConfiguration(DeviceSettingsPreferenceConst.PREF_WIDGETS);
    }

    private static WidgetLayout layoutFor(final List<WidgetType> types) {
        for (final WidgetLayout layout : new WidgetLayout[]{WidgetLayout.TOP_1_BOT_2, WidgetLayout.TWO_WIDE, WidgetLayout.TOP_2_BOT_WIDE, WidgetLayout.TOP_2_BOT_2, WidgetLayout.TWO}) {
            if (Arrays.asList(layout.getWidgetTypes()).equals(types)) {
                return layout;
            }
        }
        return null;
    }

    private Prefs getPrefs() {
        return new Prefs(GBApplication.getDeviceSpecificSharedPrefs(getDevice().getAddress()));
    }

    /**
     * @return pages as lists of "id:type" keys, from the raw page bytes stored in the preferences
     */
    private List<List<String>> getPages() {
        return decodePages(getPrefs().getString(PREF_WIDGET_PAGES, ""));
    }

    private void setPages(final List<List<String>> pages) {
        getPrefs().getPreferences().edit().putString(PREF_WIDGET_PAGES, encodePages(pages)).apply();
    }

    /**
     * Raw format, as hex: page count, then per page: 01, entry count, entries (id, type).
     */
    public static List<List<String>> decodePages(final String hex) {
        final List<List<String>> pages = new ArrayList<>();
        if (hex == null || hex.isEmpty()) {
            return pages;
        }
        final byte[] raw = GB.hexStringToByteArray(hex);
        int i = 1;
        for (int p = 0; p < (raw[0] & 0xff) && i + 1 < raw.length; p++) {
            final int count = raw[i + 1] & 0xff;
            i += 2;
            final List<String> page = new ArrayList<>();
            for (int e = 0; e < count && i + 1 < raw.length; e++, i += 2) {
                page.add((raw[i] & 0xff) + ":" + (raw[i + 1] & 0xff));
            }
            pages.add(page);
        }
        return pages;
    }

    public static String encodePages(final List<List<String>> pages) {
        final StringBuilder sb = new StringBuilder();
        sb.append(String.format("%02X", pages.size()));
        for (final List<String> page : pages) {
            sb.append("01").append(String.format("%02X", page.size()));
            for (final String key : page) {
                final String[] parts = key.split(":");
                sb.append(String.format("%02X%02X", Integer.parseInt(parts[0]), Integer.parseInt(parts[1])));
            }
        }
        return sb.toString();
    }
}
