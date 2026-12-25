/*
 * Copyright 2026 Glenn Sanson
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package fr.b0x.appletRunner.ui;

import fr.b0x.appletRunner.security.SecurityCategory;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;

/**
 * Resolution-independent anti-aliased vector icons drawn with {@link Graphics2D}.
 */
public final class VectorIcons {

    private VectorIcons() {
    }

    @FunctionalInterface
    private interface Painter {
        void paint(Graphics2D g2, int size);
    }

    private static Icon of(int size, Painter painter) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.translate(x, y);
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                painter.paint(g2, size);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    public static Icon shieldCheck(int size, Color color) {
        return of(size, (g2, s) -> {
            drawShield(g2, s, color);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(s * 0.095f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D check = new Path2D.Float();
            check.moveTo(s * 0.30f, s * 0.50f);
            check.lineTo(s * 0.44f, s * 0.64f);
            check.lineTo(s * 0.70f, s * 0.36f);
            g2.draw(check);
        });
    }

    public static Icon shieldAlert(int size, Color color) {
        return of(size, (g2, s) -> {
            drawShield(g2, s, color);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(s * 0.095f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(Math.round(s * 0.50f), Math.round(s * 0.30f), Math.round(s * 0.50f), Math.round(s * 0.54f));
            int dot = Math.max(3, Math.round(s * 0.10f));
            g2.fillOval(Math.round(s * 0.50f - dot / 2f), Math.round(s * 0.65f - dot / 2f), dot, dot);
        });
    }

    public static Icon shieldCross(int size, Color color) {
        return of(size, (g2, s) -> {
            drawShield(g2, s, color);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(s * 0.095f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(Math.round(s * 0.35f), Math.round(s * 0.35f), Math.round(s * 0.65f), Math.round(s * 0.65f));
            g2.drawLine(Math.round(s * 0.65f), Math.round(s * 0.35f), Math.round(s * 0.35f), Math.round(s * 0.65f));
        });
    }

    public static Icon windowResize(int size, Color color) {
        return of(size, (g2, s) -> {
            float pad = s * 0.10f;
            float w = s - 2 * pad;
            float h = s - 2 * pad;
            g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 30));
            g2.fillRoundRect(Math.round(pad), Math.round(pad), Math.round(w), Math.round(h), 8, 8);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(s * 0.065f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawRoundRect(Math.round(pad), Math.round(pad), Math.round(w), Math.round(h), 8, 8);
            int headerY = Math.round(pad + h * 0.28f);
            g2.drawLine(Math.round(pad), headerY, Math.round(pad + w), headerY);
            // Diagonal resize arrows inside body
            g2.drawLine(Math.round(s * 0.36f), Math.round(s * 0.68f), Math.round(s * 0.66f), Math.round(s * 0.44f));
            g2.drawLine(Math.round(s * 0.54f), Math.round(s * 0.44f), Math.round(s * 0.66f), Math.round(s * 0.44f));
            g2.drawLine(Math.round(s * 0.66f), Math.round(s * 0.44f), Math.round(s * 0.66f), Math.round(s * 0.56f));
        });
    }

    public static Icon appletList(int size, Color color) {
        return of(size, (g2, s) -> {
            g2.setColor(color);
            g2.setStroke(new BasicStroke(s * 0.075f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int pad = Math.round(s * 0.16f);
            int row1 = Math.round(s * 0.28f);
            int row2 = Math.round(s * 0.50f);
            int row3 = Math.round(s * 0.72f);
            for (int y : new int[]{row1, row2, row3}) {
                g2.fillOval(pad, y - 3, 6, 6);
                g2.drawLine(pad + 12, y, s - pad, y);
            }
        });
    }

    public static Icon forCategory(SecurityCategory category, int size) {
        if (category == null) {
            return shieldAlert(size, UiTheme.ACCENT_AMBER);
        }
        return switch (category) {
            case FILE_DELETE, PROCESS_EXEC, NATIVE_LIBRARY, JVM_CONTROL -> shieldAlert(size, UiTheme.ACCENT_RED);
            case FILE_READ, FILE_WRITE, NETWORK_EXTERNAL, SYSTEM_PROPERTY, UI_SENSITIVE, REFLECTION_AND_CLASSLOADER ->
                    shieldAlert(size, UiTheme.ACCENT_AMBER);
        };
    }

    private static void drawShield(Graphics2D g2, int s, Color color) {
        Path2D shield = new Path2D.Float();
        shield.moveTo(s * 0.50f, s * 0.06f);
        shield.lineTo(s * 0.88f, s * 0.20f);
        shield.lineTo(s * 0.88f, s * 0.48f);
        shield.curveTo(s * 0.88f, s * 0.72f, s * 0.68f, s * 0.87f, s * 0.50f, s * 0.94f);
        shield.curveTo(s * 0.32f, s * 0.87f, s * 0.12f, s * 0.72f, s * 0.12f, s * 0.48f);
        shield.lineTo(s * 0.12f, s * 0.20f);
        shield.closePath();
        g2.setColor(color);
        g2.fill(shield);
    }
}
