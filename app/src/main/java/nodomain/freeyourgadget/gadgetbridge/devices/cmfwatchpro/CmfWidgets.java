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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.capabilities.widgets.WidgetType;

/**
 * Widget catalogue of the CMF Watch Pro 2, as offered by the official app (fw 1.0.0.73). Most
 * sections come in the same variants, with consecutive component ids.
 */
public final class CmfWidgets {
    public static final class Widget {
        public final int id;
        public final String name;
        public final WidgetType type;
        /** Sport widgets: the component type byte is the sport (CmfActivityType code) */
        public final boolean sport;

        Widget(final int id, final String name, final WidgetType type, final boolean sport) {
            this.id = id;
            this.name = name;
            this.type = type;
            this.sport = sport;
        }
    }

    public static final List<Widget> WIDGETS;

    static {
        final List<Widget> widgets = new ArrayList<>();

        final String[] metrics = {"Steps", "Calories", "Stand", "Active minutes", "Heart rate", "Blood oxygen", "Stress", "Sleep"};
        for (int i = 0; i < metrics.length; i++) {
            final int base = 1 + 6 * i;
            widgets.add(new Widget(base, metrics[i] + " (chart)", WidgetType.WIDE, false));
            widgets.add(new Widget(base + 1, metrics[i] + " (round)", WidgetType.SMALL, false));
            widgets.add(new Widget(base + 2, metrics[i] + " (square)", WidgetType.SMALL, false));
            widgets.add(new Widget(base + 3, metrics[i] + " (small chart)", WidgetType.SMALL, false));
            widgets.add(new Widget(base + 4, metrics[i] + " (round, color)", WidgetType.SMALL, false));
            widgets.add(new Widget(base + 5, metrics[i] + " (square, color)", WidgetType.SMALL, false));
        }

        widgets.add(new Widget(49, "Weather (now)", WidgetType.WIDE, false));
        widgets.add(new Widget(97, "Weather (hourly)", WidgetType.WIDE, false));
        addSmall(widgets, "Weather", 50, 51, 52, 53);

        widgets.add(new Widget(54, "Timer", WidgetType.WIDE, false));
        addSmall(widgets, "Timer", 55, 56, 57, 58);
        addSmall(widgets, "Breathing", 59, 60, 61, 62);
        addSmall(widgets, "Stopwatch", 63, 65, 66, 67);
        addSmall(widgets, "Battery", 68, 69, 70, 71);

        widgets.add(new Widget(72, "Recent calls", WidgetType.WIDE, false));
        addSmall(widgets, "Recent calls", 73, 74, 75, 76);
        widgets.add(new Widget(77, "Contacts", WidgetType.WIDE, false));
        addSmall(widgets, "Contacts", 78, 79, 80, 81);
        widgets.add(new Widget(82, "Dial pad", WidgetType.WIDE, false));
        addSmall(widgets, "Dial pad", 83, 84, 85, 86);

        widgets.add(new Widget(87, "Workout", WidgetType.WIDE, true));
        widgets.add(new Widget(88, "Workout (round)", WidgetType.SMALL, true));
        widgets.add(new Widget(89, "Workout (square)", WidgetType.SMALL, true));
        widgets.add(new Widget(90, "Workout (round, color)", WidgetType.SMALL, true));
        widgets.add(new Widget(91, "Workout (square, color)", WidgetType.SMALL, true));

        widgets.add(new Widget(92, "Music", WidgetType.WIDE, false));
        widgets.add(new Widget(93, "Activity record", WidgetType.WIDE, false));
        widgets.add(new Widget(94, "Active score", WidgetType.WIDE, false));
        widgets.add(new Widget(96, "Cycles", WidgetType.WIDE, false));

        WIDGETS = Collections.unmodifiableList(widgets);
    }

    private CmfWidgets() {
    }

    private static void addSmall(final List<Widget> widgets, final String name, final int round, final int square, final int roundColor, final int squareColor) {
        widgets.add(new Widget(round, name + " (round)", WidgetType.SMALL, false));
        widgets.add(new Widget(square, name + " (square)", WidgetType.SMALL, false));
        widgets.add(new Widget(roundColor, name + " (round, color)", WidgetType.SMALL, false));
        widgets.add(new Widget(squareColor, name + " (square, color)", WidgetType.SMALL, false));
    }

    @Nullable
    public static Widget find(final int id) {
        for (final Widget widget : WIDGETS) {
            if (widget.id == id) {
                return widget;
            }
        }
        return null;
    }
}
