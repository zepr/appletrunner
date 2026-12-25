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
import fr.b0x.appletRunner.security.SecurityCategory;
import fr.b0x.appletRunner.security.SecurityDecision;
import fr.b0x.appletRunner.security.SecurityRequest;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Professional modal security prompt shown whenever an untrusted applet attempts
 * a sensitive operation (file I/O, external network, process execution, etc.).
 */
public final class SecurityPromptDialog extends JDialog {

    private SecurityDecision decision = SecurityDecision.DENY;

    private SecurityPromptDialog(Frame owner, String appletName, SecurityRequest request) {
        super(owner, I18n.get("dialog.sec.title"), true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        boolean highSeverity = request.category() == SecurityCategory.PROCESS_EXEC
                || request.category() == SecurityCategory.FILE_DELETE
                || request.category() == SecurityCategory.NATIVE_LIBRARY
                || request.category() == SecurityCategory.JVM_CONTROL;
        Color accent = highSeverity ? UiTheme.ACCENT_RED : UiTheme.ACCENT_AMBER;
        Color bannerBg = highSeverity ? UiTheme.ACCENT_RED_BG : UiTheme.ACCENT_AMBER_BG;

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(UiTheme.BG_CANVAS);

        root.add(UiTheme.createHeaderBanner(
                VectorIcons.forCategory(request.category(), 40),
                I18n.get("dialog.sec.header"),
                I18n.format("dialog.sec.subtitle", appletName),
                accent,
                bannerBg
        ), BorderLayout.NORTH);

        JPanel bodyWrap = new JPanel(new BorderLayout());
        bodyWrap.setOpaque(false);
        bodyWrap.setBorder(new EmptyBorder(16, 18, 16, 18));

        JPanel card = UiTheme.createCardPanel();
        card.setLayout(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.anchor = GridBagConstraints.NORTHWEST;

        addRow(card, gbc, 0, I18n.get("dialog.sec.label.category"),
                UiTheme.createBadge(request.category().displayName(), accent, bannerBg));

        JLabel actionLbl = new JLabel(request.action());
        actionLbl.setFont(UiTheme.FONT_BODY_BOLD);
        actionLbl.setForeground(UiTheme.TEXT_PRIMARY);
        addRow(card, gbc, 1, I18n.get("dialog.sec.label.action"), actionLbl);

        JTextArea targetArea = UiTheme.createReadOnlyMonoArea(request.target(), 2);
        JScrollPane targetScroll = new JScrollPane(targetArea);
        targetScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_LIGHT, 1));
        targetScroll.setPreferredSize(new Dimension(420, 56));
        addRow(card, gbc, 2, I18n.get("dialog.sec.label.target"), targetScroll);

        addRow(card, gbc, 3, I18n.get("dialog.sec.label.caller"),
                UiTheme.createReadOnlyMonoField(request.caller()));

        bodyWrap.add(card, BorderLayout.CENTER);
        root.add(bodyWrap, BorderLayout.CENTER);

        // Footer with clear visual hierarchy
        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.setBackground(UiTheme.BG_SURFACE);
        footer.setBorder(UiTheme.createFooterBorder());

        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        topRow.setOpaque(false);

        JButton allowCategoryBtn = UiTheme.createSecondaryButton(I18n.get("dialog.sec.btn.allowCategory"));
        allowCategoryBtn.addActionListener(e -> {
            decision = SecurityDecision.ALLOW_CATEGORY;
            dispose();
        });
        JButton allowAllBtn = UiTheme.createSecondaryButton(I18n.get("dialog.sec.btn.allowAll"));
        allowAllBtn.addActionListener(e -> {
            decision = SecurityDecision.ALLOW_ALL;
            dispose();
        });
        topRow.add(allowCategoryBtn);
        topRow.add(allowAllBtn);

        JPanel bottomRow = new JPanel(new BorderLayout());
        bottomRow.setOpaque(false);

        JButton abortBtn = UiTheme.createDangerOutlineButton(I18n.get("dialog.sec.btn.abort"));
        abortBtn.addActionListener(e -> {
            decision = SecurityDecision.ABORT_APPLET;
            dispose();
        });
        bottomRow.add(abortBtn, BorderLayout.WEST);

        JPanel primaryActions = new JPanel();
        primaryActions.setOpaque(false);
        primaryActions.setLayout(new BoxLayout(primaryActions, BoxLayout.X_AXIS));

        JButton allowOnceBtn = UiTheme.createPrimaryButton(I18n.get("dialog.sec.btn.allowOnce"), UiTheme.ACCENT_BLUE);
        allowOnceBtn.addActionListener(e -> {
            decision = SecurityDecision.ALLOW_ONCE;
            dispose();
        });
        JButton denyBtn = UiTheme.createPrimaryButton(I18n.get("dialog.sec.btn.deny"), UiTheme.TEXT_PRIMARY);
        denyBtn.addActionListener(e -> {
            decision = SecurityDecision.DENY;
            dispose();
        });

        primaryActions.add(allowOnceBtn);
        primaryActions.add(Box.createHorizontalStrut(8));
        primaryActions.add(denyBtn);
        bottomRow.add(primaryActions, BorderLayout.EAST);

        footer.add(topRow, BorderLayout.NORTH);
        footer.add(bottomRow, BorderLayout.SOUTH);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(denyBtn);
        getRootPane().registerKeyboardAction(
                e -> {
                    decision = SecurityDecision.DENY;
                    dispose();
                },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        pack();
        Dimension finalSize = UiTheme.ensureMinSize(getSize(), 640, 420);
        setMinimumSize(finalSize);
        setSize(finalSize);
        setLocationRelativeTo(owner);
    }

    private static void addRow(JPanel panel, GridBagConstraints gbc, int row, String label, JComponent value) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        JLabel l = new JLabel(label + " :");
        l.setFont(UiTheme.FONT_SMALL);
        l.setForeground(UiTheme.TEXT_SECONDARY);
        panel.add(l, gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        gbc.fill = value instanceof JLabel ? GridBagConstraints.NONE : GridBagConstraints.HORIZONTAL;
        panel.add(value, gbc);
    }

    public static SecurityDecision prompt(Frame owner, String appletName, SecurityRequest request) {
        UiTheme.installLookAndFeel();
        if (SwingUtilities.isEventDispatchThread()) {
            SecurityPromptDialog dlg = new SecurityPromptDialog(owner, appletName, request);
            dlg.setVisible(true);
            return dlg.decision;
        }
        AtomicReference<SecurityDecision> ref = new AtomicReference<>(SecurityDecision.DENY);
        try {
            SwingUtilities.invokeAndWait(() -> {
                SecurityPromptDialog dlg = new SecurityPromptDialog(owner, appletName, request);
                dlg.setVisible(true);
                ref.set(dlg.decision);
            });
        } catch (Exception e) {
            return SecurityDecision.DENY;
        }
        return ref.get();
    }
}
