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

import fr.b0x.appletRunner.i18n.I18n;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.KeyStroke;
import javax.swing.SpinnerNumberModel;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.util.Optional;

/**
 * Professional modal dialog prompting the user for applet viewport width & height
 * when no valid dimensions are present in the HTML page.
 */
public final class DimensionDialog extends JDialog {

    private final JSpinner widthSpinner;
    private final JSpinner heightSpinner;
    private Dimension result;

    private DimensionDialog(Frame owner, String appletName, int defaultW, int defaultH) {
        super(owner, I18n.get("dialog.dim.title"), true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(true);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(UiTheme.BG_CANVAS);

        root.add(UiTheme.createHeaderBanner(
                VectorIcons.windowResize(36, UiTheme.ACCENT_BLUE),
                I18n.get("dialog.dim.header"),
                I18n.format("dialog.dim.subtitle", appletName),
                UiTheme.ACCENT_BLUE,
                UiTheme.ACCENT_BLUE_BG
        ), BorderLayout.NORTH);

        JPanel contentWrap = new JPanel(new BorderLayout());
        contentWrap.setOpaque(false);
        contentWrap.setBorder(new EmptyBorder(16, 18, 16, 18));

        JPanel card = UiTheme.createCardPanel();
        card.setLayout(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.anchor = GridBagConstraints.WEST;

        widthSpinner = new JSpinner(new SpinnerNumberModel(defaultW, 100, 4096, 10));
        heightSpinner = new JSpinner(new SpinnerNumberModel(defaultH, 100, 4096, 10));
        widthSpinner.setFont(UiTheme.FONT_BODY);
        heightSpinner.setFont(UiTheme.FONT_BODY);
        widthSpinner.setPreferredSize(new Dimension(130, 30));
        heightSpinner.setPreferredSize(new Dimension(130, 30));

        JLabel wLabel = new JLabel(I18n.get("dialog.dim.width"));
        wLabel.setFont(UiTheme.FONT_BODY_BOLD);
        wLabel.setForeground(UiTheme.TEXT_PRIMARY);
        JLabel hLabel = new JLabel(I18n.get("dialog.dim.height"));
        hLabel.setFont(UiTheme.FONT_BODY_BOLD);
        hLabel.setForeground(UiTheme.TEXT_PRIMARY);

        gbc.gridx = 0; gbc.gridy = 0;
        card.add(wLabel, gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL; gbc.weightx = 1.0;
        card.add(widthSpinner, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.fill = GridBagConstraints.NONE; gbc.weightx = 0;
        card.add(hLabel, gbc);
        gbc.gridx = 1; gbc.fill = GridBagConstraints.HORIZONTAL; gbc.weightx = 1.0;
        card.add(heightSpinner, gbc);

        // Quick preset buttons
        JLabel presetLabel = new JLabel(I18n.get("dialog.dim.presets"));
        presetLabel.setFont(UiTheme.FONT_SMALL);
        presetLabel.setForeground(UiTheme.TEXT_SECONDARY);

        JPanel presets = new JPanel(new GridLayout(1, 4, 8, 0));
        presets.setOpaque(false);
        int[][] dims = {{640, 480}, {800, 600}, {1024, 768}, {1280, 720}};
        for (int[] d : dims) {
            JButton pBtn = UiTheme.createSecondaryButton(d[0] + "×" + d[1]);
            pBtn.setFont(UiTheme.FONT_SMALL);
            pBtn.setBorder(new EmptyBorder(6, 10, 6, 10));
            pBtn.addActionListener(e -> {
                widthSpinner.setValue(d[0]);
                heightSpinner.setValue(d[1]);
            });
            presets.add(pBtn);
        }

        gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 2; gbc.fill = GridBagConstraints.HORIZONTAL; gbc.weightx = 1.0;
        gbc.insets = new Insets(12, 6, 4, 6);
        card.add(presetLabel, gbc);
        gbc.gridy = 3; gbc.insets = new Insets(2, 6, 6, 6);
        card.add(presets, gbc);

        contentWrap.add(card, BorderLayout.CENTER);
        root.add(contentWrap, BorderLayout.CENTER);

        // Footer
        JPanel footer = UiTheme.createFooterPanel();
        JPanel btnPanel = new JPanel();
        btnPanel.setOpaque(false);
        btnPanel.setLayout(new BoxLayout(btnPanel, BoxLayout.X_AXIS));

        JButton cancelBtn = UiTheme.createSecondaryButton(I18n.get("dialog.dim.cancel"));
        cancelBtn.addActionListener(e -> {
            result = null;
            dispose();
        });

        JButton okBtn = UiTheme.createPrimaryButton(I18n.get("dialog.dim.ok"), UiTheme.ACCENT_BLUE);
        okBtn.addActionListener(e -> {
            result = new Dimension((Integer) widthSpinner.getValue(), (Integer) heightSpinner.getValue());
            dispose();
        });

        btnPanel.add(cancelBtn);
        btnPanel.add(Box.createHorizontalStrut(8));
        btnPanel.add(okBtn);
        footer.add(btnPanel, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(okBtn);
        getRootPane().registerKeyboardAction(
                e -> {
                    result = null;
                    dispose();
                },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        pack();
        Dimension finalSize = UiTheme.ensureMinSize(getSize(), 520, 360);
        setMinimumSize(finalSize);
        setSize(finalSize);
        setLocationRelativeTo(owner);
    }

    public static Optional<Dimension> prompt(Frame owner, String appletName, Integer initialW, Integer initialH) {
        UiTheme.installLookAndFeel();
        int defW = (initialW != null && initialW >= 100) ? initialW : 800;
        int defH = (initialH != null && initialH >= 100) ? initialH : 600;
        DimensionDialog dialog = new DimensionDialog(owner, appletName, defW, defH);
        dialog.setVisible(true);
        return Optional.ofNullable(dialog.result);
    }
}
