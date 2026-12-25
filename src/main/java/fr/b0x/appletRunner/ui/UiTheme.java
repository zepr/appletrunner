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

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;

/**
 * Pure-Swing professional design system: consistent slate/blue palette, crisp typography,
 * rounded card containers, status pill badges, and header banners.
 */
public final class UiTheme {

    public static final Color BG_CANVAS = new Color(0xF8, 0xFA, 0xFC);
    public static final Color BG_SURFACE = Color.WHITE;
    public static final Color BG_SUBTLE = new Color(0xF1, 0xF5, 0xF9);
    public static final Color BORDER_SUBTLE = new Color(0xCB, 0xD5, 0xE1);
    public static final Color BORDER_LIGHT = new Color(0xE2, 0xE8, 0xF0);

    public static final Color TEXT_PRIMARY = new Color(0x0F, 0x17, 0x2A);
    public static final Color TEXT_SECONDARY = new Color(0x47, 0x55, 0x69);
    public static final Color TEXT_MUTED = new Color(0x64, 0x74, 0x8B);

    public static final Color ACCENT_BLUE = new Color(0x25, 0x63, 0xEB);
    public static final Color ACCENT_BLUE_BG = new Color(0xEF, 0xF6, 0xFF);
    public static final Color ACCENT_GREEN = new Color(0x05, 0x96, 0x69);
    public static final Color ACCENT_GREEN_BG = new Color(0xEC, 0xFD, 0xF5);
    public static final Color ACCENT_AMBER = new Color(0xD9, 0x77, 0x06);
    public static final Color ACCENT_AMBER_BG = new Color(0xFF, 0xFB, 0xEB);
    public static final Color ACCENT_RED = new Color(0xDC, 0x26, 0x26);
    public static final Color ACCENT_RED_BG = new Color(0xFE, 0xF2, 0xF2);

    public static final Font FONT_TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 16);
    public static final Font FONT_SECTION = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    public static final Font FONT_BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    public static final Font FONT_BODY_BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    public static final Font FONT_SMALL = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    public static final Font FONT_BADGE = new Font(Font.SANS_SERIF, Font.BOLD, 11);
    public static final Font FONT_MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    private static volatile boolean initialized;

    private UiTheme() {
    }

    public static synchronized void installLookAndFeel() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    UIManager.put("control", BG_CANVAS);
                    UIManager.put("nimbusBase", new Color(0x1E, 0x3A, 0x5F));
                    UIManager.put("nimbusBlueGrey", BORDER_LIGHT);
                    UIManager.put("nimbusFocus", ACCENT_BLUE);
                    UIManager.put("nimbusSelectionBackground", ACCENT_BLUE);
                    UIManager.put("text", TEXT_PRIMARY);
                    return;
                }
            }
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
    }

    public static JPanel createHeaderBanner(Icon icon, String title, String subtitle, Color accentColor, Color bgColor) {
        JPanel banner = new JPanel(new BorderLayout(14, 0));
        banner.setBackground(bgColor);
        banner.setBorder(new CompoundBorder(
                BorderFactory.createMatteBorder(0, 5, 1, 0, accentColor),
                new CompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 0, 0, BORDER_LIGHT),
                        new EmptyBorder(16, 16, 16, 20)
                )
        ));

        JLabel iconLabel = new JLabel(icon);
        iconLabel.setVerticalAlignment(JLabel.TOP);
        banner.add(iconLabel, BorderLayout.WEST);

        JPanel textPanel = new JPanel();
        textPanel.setOpaque(false);
        textPanel.setLayout(new BoxLayout(textPanel, BoxLayout.Y_AXIS));

        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(FONT_TITLE);
        titleLabel.setForeground(TEXT_PRIMARY);
        titleLabel.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        textPanel.add(titleLabel);

        if (subtitle != null && !subtitle.isBlank()) {
            textPanel.add(Box.createVerticalStrut(4));
            JLabel subLabel = new JLabel("<html><body style='width:380px'>" + escapeHtml(subtitle) + "</body></html>");
            subLabel.setFont(FONT_SMALL);
            subLabel.setForeground(TEXT_SECONDARY);
            subLabel.setAlignmentX(JComponent.LEFT_ALIGNMENT);
            textPanel.add(subLabel);
        }

        banner.add(textPanel, BorderLayout.CENTER);
        return banner;
    }

    public static JPanel createCardPanel() {
        JPanel card = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.setColor(BORDER_SUBTLE);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBackground(BG_SURFACE);
        card.setBorder(new EmptyBorder(14, 16, 14, 16));
        return card;
    }

    public static JLabel createBadge(String text, Color fg, Color bg) {
        JLabel badge = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
                g2.setColor(new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 90));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setOpaque(false);
        badge.setFont(FONT_BADGE);
        badge.setForeground(fg);
        badge.setBorder(new EmptyBorder(3, 10, 3, 10));
        return badge;
    }

    public static JButton createPrimaryButton(String text, Color bg) {
        return createStyledButton(text, bg, Color.WHITE, bg.darker());
    }

    public static JButton createSecondaryButton(String text) {
        return createStyledButton(text, BG_SURFACE, TEXT_PRIMARY, BORDER_SUBTLE);
    }

    public static JButton createDangerOutlineButton(String text) {
        return createStyledButton(text, ACCENT_RED_BG, ACCENT_RED, new Color(0xF8, 0x71, 0x71));
    }

    private static JButton createStyledButton(String text, Color bg, Color fg, Color borderColor) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = bg;
                if (!isEnabled()) {
                    fill = BG_SUBTLE;
                } else if (getModel().isPressed()) {
                    fill = bg.darker();
                } else if (getModel().isRollover()) {
                    fill = bg.equals(BG_SURFACE) ? BG_SUBTLE : blend(bg, Color.WHITE, 0.12f);
                }
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                g2.setColor(isEnabled() ? borderColor : BORDER_LIGHT);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setFont(FONT_BODY_BOLD);
        btn.setForeground(fg);
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setMargin(new Insets(7, 14, 7, 14));
        btn.setBorder(new EmptyBorder(7, 14, 7, 14));
        return btn;
    }

    public static JTextField createReadOnlyMonoField(String text) {
        JTextField field = new JTextField(text != null ? text : "");
        field.setEditable(false);
        field.setFont(FONT_MONO);
        field.setForeground(TEXT_PRIMARY);
        field.setBackground(BG_SUBTLE);
        field.setBorder(new CompoundBorder(
                BorderFactory.createLineBorder(BORDER_LIGHT, 1, true),
                new EmptyBorder(6, 8, 6, 8)
        ));
        field.setCaretPosition(0);
        return field;
    }

    public static JTextArea createReadOnlyMonoArea(String text, int rows) {
        JTextArea area = new JTextArea(text != null ? text : "", rows, 40);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(false);
        area.setFont(FONT_MONO);
        area.setForeground(TEXT_PRIMARY);
        area.setBackground(BG_SUBTLE);
        area.setBorder(new EmptyBorder(6, 8, 6, 8));
        area.setCaretPosition(0);
        return area;
    }

    public static Border createFooterBorder() {
        return new CompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER_LIGHT),
                new EmptyBorder(12, 16, 12, 16)
        );
    }

    public static JPanel createFooterPanel() {
        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setBackground(BG_SURFACE);
        footer.setBorder(createFooterBorder());
        return footer;
    }

    private static Color blend(Color c1, Color c2, float ratio) {
        float inv = 1f - ratio;
        int r = Math.min(255, Math.round(c1.getRed() * inv + c2.getRed() * ratio));
        int g = Math.min(255, Math.round(c1.getGreen() * inv + c2.getGreen() * ratio));
        int b = Math.min(255, Math.round(c1.getBlue() * inv + c2.getBlue() * ratio));
        return new Color(r, g, b);
    }

    public static Dimension ensureMinSize(Dimension current, int minW, int minH) {
        return new Dimension(Math.max(current.width, minW), Math.max(current.height, minH));
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\n", "<br>");
    }
}
