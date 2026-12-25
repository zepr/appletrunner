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
import fr.b0x.appletRunner.security.cert.CertificateDetails;
import fr.b0x.appletRunner.security.cert.JarSignatureInfo;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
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
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;

/**
 * Professional X.509 certificate inspection & trust decision dialog for signed applets
 * (explicitly supporting expired certificates with clear warning badges and full certificate metadata).
 */
public final class CertificateTrustDialog extends JDialog {

    public enum TrustChoice {
        TRUST_SENSITIVE,
        RUN_RESTRICTED,
        REJECT
    }

    private TrustChoice choice = TrustChoice.REJECT;

    private CertificateTrustDialog(Frame owner, String appletName, JarSignatureInfo sigInfo, boolean readOnlyMode) {
        super(owner, I18n.get("dialog.cert.title"), true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        DateTimeFormatter dateFmt = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM)
                .withLocale(I18n.getLocale())
                .withZone(ZoneId.systemDefault());

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(UiTheme.BG_CANVAS);

        // Banner based on signature status
        Color accent;
        Color bannerBg;
        Icon icon;
        String header;
        String subtitle;

        CertificateDetails primary = sigInfo.primaryCertificate();
        switch (sigInfo.status()) {
            case SIGNED_VALID -> {
                accent = UiTheme.ACCENT_GREEN;
                bannerBg = UiTheme.ACCENT_GREEN_BG;
                icon = VectorIcons.shieldCheck(40, accent);
                header = I18n.get("dialog.cert.header.valid");
                subtitle = I18n.format("dialog.cert.subtitle.valid", appletName);
            }
            case SIGNED_EXPIRED -> {
                accent = UiTheme.ACCENT_AMBER;
                bannerBg = UiTheme.ACCENT_AMBER_BG;
                icon = VectorIcons.shieldAlert(40, accent);
                header = I18n.get("dialog.cert.header.expired");
                String expDate = primary != null ? formatInstant(primary.notAfter(), dateFmt) : "?";
                subtitle = I18n.format("dialog.cert.subtitle.expired", expDate);
            }
            case SIGNED_NOT_YET_VALID -> {
                accent = UiTheme.ACCENT_AMBER;
                bannerBg = UiTheme.ACCENT_AMBER_BG;
                icon = VectorIcons.shieldAlert(40, accent);
                header = I18n.get("dialog.cert.header.notyetvalid");
                String startDate = primary != null ? formatInstant(primary.notBefore(), dateFmt) : "?";
                subtitle = I18n.format("dialog.cert.subtitle.notyetvalid", startDate);
            }
            default -> {
                accent = UiTheme.ACCENT_RED;
                bannerBg = UiTheme.ACCENT_RED_BG;
                icon = VectorIcons.shieldCross(40, accent);
                header = I18n.get("dialog.cert.header.invalid");
                subtitle = I18n.get("dialog.cert.subtitle.invalid");
            }
        }

        root.add(UiTheme.createHeaderBanner(icon, header, subtitle, accent, bannerBg), BorderLayout.NORTH);

        // Main Body
        JPanel body = new JPanel(new BorderLayout(0, 12));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(14, 18, 14, 18));

        // Status Badges row
        JPanel badges = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        badges.setOpaque(false);
        switch (sigInfo.status()) {
            case SIGNED_VALID -> badges.add(UiTheme.createBadge(I18n.get("dialog.cert.badge.valid"), UiTheme.ACCENT_GREEN, UiTheme.ACCENT_GREEN_BG));
            case SIGNED_EXPIRED -> badges.add(UiTheme.createBadge(I18n.get("dialog.cert.badge.expired"), UiTheme.ACCENT_AMBER, UiTheme.ACCENT_AMBER_BG));
            case SIGNED_NOT_YET_VALID -> badges.add(UiTheme.createBadge(I18n.get("dialog.cert.badge.notyetvalid"), UiTheme.ACCENT_AMBER, UiTheme.ACCENT_AMBER_BG));
            default -> badges.add(UiTheme.createBadge(I18n.get("dialog.cert.badge.invalid"), UiTheme.ACCENT_RED, UiTheme.ACCENT_RED_BG));
        }
        if (primary != null) {
            if (primary.trustedByJvmCa()) {
                badges.add(UiTheme.createBadge(I18n.get("dialog.cert.badge.ca"), UiTheme.ACCENT_BLUE, UiTheme.ACCENT_BLUE_BG));
            } else if (primary.selfSigned()) {
                badges.add(UiTheme.createBadge(I18n.get("dialog.cert.badge.selfsigned"), UiTheme.TEXT_SECONDARY, UiTheme.BG_SUBTLE));
            }
        }
        body.add(badges, BorderLayout.NORTH);

        // Tabs
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(UiTheme.FONT_BODY_BOLD);
        tabs.addTab(I18n.get("dialog.cert.tab.summary"), buildSummaryTab(sigInfo, dateFmt));
        if (!sigInfo.certificateChain().isEmpty()) {
            tabs.addTab(I18n.get("dialog.cert.tab.details"), buildDetailsTab(sigInfo.certificateChain(), dateFmt));
        }
        body.add(tabs, BorderLayout.CENTER);
        root.add(body, BorderLayout.CENTER);

        // Footer buttons
        JPanel footer = UiTheme.createFooterPanel();
        if (readOnlyMode) {
            JButton closeBtn = UiTheme.createPrimaryButton(I18n.get("dialog.cert.btn.close"), UiTheme.ACCENT_BLUE);
            closeBtn.addActionListener(e -> dispose());
            footer.add(closeBtn, BorderLayout.EAST);
            getRootPane().setDefaultButton(closeBtn);
        } else {
            JButton rejectBtn = UiTheme.createDangerOutlineButton(I18n.get("dialog.cert.btn.reject"));
            rejectBtn.addActionListener(e -> {
                choice = TrustChoice.REJECT;
                dispose();
            });
            footer.add(rejectBtn, BorderLayout.WEST);

            JPanel rightBtns = new JPanel();
            rightBtns.setOpaque(false);
            rightBtns.setLayout(new BoxLayout(rightBtns, BoxLayout.X_AXIS));

            JButton restrictedBtn = UiTheme.createSecondaryButton(I18n.get("dialog.cert.btn.restricted"));
            restrictedBtn.addActionListener(e -> {
                choice = TrustChoice.RUN_RESTRICTED;
                dispose();
            });
            rightBtns.add(restrictedBtn);

            boolean allowTrust = sigInfo.status() != JarSignatureInfo.Status.INVALID_SIGNATURE;
            JButton trustBtn = UiTheme.createPrimaryButton(
                    I18n.get("dialog.cert.btn.trust"),
                    sigInfo.status() == JarSignatureInfo.Status.SIGNED_VALID ? UiTheme.ACCENT_GREEN : UiTheme.ACCENT_AMBER
            );
            trustBtn.setEnabled(allowTrust);
            trustBtn.addActionListener(e -> {
                choice = TrustChoice.TRUST_SENSITIVE;
                dispose();
            });
            rightBtns.add(Box.createHorizontalStrut(8));
            rightBtns.add(trustBtn);

            footer.add(rightBtns, BorderLayout.EAST);
            getRootPane().setDefaultButton(restrictedBtn);
        }
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().registerKeyboardAction(
                e -> {
                    choice = TrustChoice.REJECT;
                    dispose();
                },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        pack();
        Dimension finalSize = UiTheme.ensureMinSize(getSize(), 700, 520);
        setMinimumSize(new Dimension(640, 470));
        setSize(finalSize);
        setLocationRelativeTo(owner);
    }

    private JPanel buildSummaryTab(JarSignatureInfo sigInfo, DateTimeFormatter dateFmt) {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(UiTheme.BG_CANVAS);
        wrap.setBorder(new EmptyBorder(10, 4, 4, 4));

        JPanel card = UiTheme.createCardPanel();
        card.setLayout(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.anchor = GridBagConstraints.NORTHWEST;

        int row = 0;
        CertificateDetails cert = sigInfo.primaryCertificate();
        if (cert != null) {
            addRow(card, gbc, row++, I18n.get("dialog.cert.field.subject"), boldLabel(cert.subjectSummary()));
            addRow(card, gbc, row++, I18n.get("dialog.cert.field.issuer"), normalLabel(cert.issuerSummary()));
            String range = I18n.format("dialog.cert.validity.range",
                    formatInstant(cert.notBefore(), dateFmt),
                    formatInstant(cert.notAfter(), dateFmt));
            JLabel validityLbl = normalLabel(range);
            if (cert.expired() || cert.notYetValid()) {
                validityLbl.setForeground(UiTheme.ACCENT_AMBER);
                validityLbl.setFont(UiTheme.FONT_BODY_BOLD);
            }
            addRow(card, gbc, row++, I18n.get("dialog.cert.field.validity"), validityLbl);
            addRow(card, gbc, row++, I18n.get("dialog.cert.field.sha256"), UiTheme.createReadOnlyMonoField(cert.sha256Fingerprint()));
        } else if (sigInfo.errorMessage() != null) {
            JTextArea err = UiTheme.createReadOnlyMonoArea(sigInfo.errorMessage(), 3);
            err.setForeground(UiTheme.ACCENT_RED);
            addRow(card, gbc, row++, I18n.get("dialog.cert.badge.invalid"), new JScrollPane(err));
        }

        addRow(card, gbc, row, I18n.get("dialog.cert.field.jars"),
                normalLabel(String.join(", ", sigInfo.analyzedJars())));

        wrap.add(card, BorderLayout.NORTH);
        return wrap;
    }

    private JPanel buildDetailsTab(List<CertificateDetails> chain, DateTimeFormatter dateFmt) {
        JPanel wrap = new JPanel(new BorderLayout(0, 8));
        wrap.setBackground(UiTheme.BG_CANVAS);
        wrap.setBorder(new EmptyBorder(10, 4, 4, 4));

        JPanel fieldsPanel = UiTheme.createCardPanel();
        fieldsPanel.setLayout(new GridBagLayout());

        Runnable populate = () -> populateCertDetails(fieldsPanel, chain.get(0), dateFmt);
        if (chain.size() > 1) {
            JPanel selectorBar = new JPanel(new BorderLayout(8, 0));
            selectorBar.setOpaque(false);
            JLabel lbl = new JLabel(I18n.get("dialog.cert.field.chain") + ":");
            lbl.setFont(UiTheme.FONT_SMALL);
            lbl.setForeground(UiTheme.TEXT_SECONDARY);
            String[] items = new String[chain.size()];
            for (int i = 0; i < chain.size(); i++) {
                items[i] = "[" + (i + 1) + "] " + chain.get(i).subjectSummary();
            }
            JComboBox<String> combo = new JComboBox<>(items);
            combo.setFont(UiTheme.FONT_SMALL);
            combo.addActionListener(e -> {
                int idx = combo.getSelectedIndex();
                if (idx >= 0 && idx < chain.size()) {
                    populateCertDetails(fieldsPanel, chain.get(idx), dateFmt);
                }
            });
            selectorBar.add(lbl, BorderLayout.WEST);
            selectorBar.add(combo, BorderLayout.CENTER);
            wrap.add(selectorBar, BorderLayout.NORTH);
        }

        populate.run();

        JScrollPane scroll = new JScrollPane(fieldsPanel);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(UiTheme.BG_CANVAS);
        wrap.add(scroll, BorderLayout.CENTER);
        return wrap;
    }

    private void populateCertDetails(JPanel panel, CertificateDetails cert, DateTimeFormatter dateFmt) {
        panel.removeAll();
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 6, 5, 6);
        gbc.anchor = GridBagConstraints.NORTHWEST;

        int row = 0;
        addRow(panel, gbc, row++, I18n.get("dialog.cert.field.subjectDn"), UiTheme.createReadOnlyMonoField(cert.subjectDn()));
        addRow(panel, gbc, row++, I18n.get("dialog.cert.field.issuerDn"), UiTheme.createReadOnlyMonoField(cert.issuerDn()));
        addRow(panel, gbc, row++, I18n.get("dialog.cert.field.validFrom"), normalLabel(formatInstant(cert.notBefore(), dateFmt)));
        addRow(panel, gbc, row++, I18n.get("dialog.cert.field.validUntil"), normalLabel(formatInstant(cert.notAfter(), dateFmt)));
        addRow(panel, gbc, row++, I18n.get("dialog.cert.field.serial"), UiTheme.createReadOnlyMonoField(cert.serialNumberHex()));
        addRow(panel, gbc, row++, I18n.get("dialog.cert.field.sigAlg"), normalLabel(cert.signatureAlgorithm()));
        addRow(panel, gbc, row++, I18n.get("dialog.cert.field.pubKey"), normalLabel(cert.publicKeyInfo()));
        addRow(panel, gbc, row++, I18n.get("dialog.cert.field.sha256"), UiTheme.createReadOnlyMonoField(cert.sha256Fingerprint()));
        addRow(panel, gbc, row, I18n.get("dialog.cert.field.sha1"), UiTheme.createReadOnlyMonoField(cert.sha1Fingerprint()));

        panel.revalidate();
        panel.repaint();
    }

    private static void addRow(JPanel panel, GridBagConstraints gbc, int row, String label, JComponent value) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0.0;
        gbc.fill = GridBagConstraints.NONE;
        JLabel l = new JLabel(label + " :");
        l.setFont(UiTheme.FONT_SMALL);
        l.setForeground(UiTheme.TEXT_SECONDARY);
        panel.add(l, gbc);

        gbc.gridx = 1;
        gbc.weightx = 1.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        panel.add(value, gbc);
    }

    private static JLabel boldLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(UiTheme.FONT_BODY_BOLD);
        l.setForeground(UiTheme.TEXT_PRIMARY);
        return l;
    }

    private static JLabel normalLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(UiTheme.FONT_BODY);
        l.setForeground(UiTheme.TEXT_PRIMARY);
        return l;
    }

    private static String formatInstant(Instant instant, DateTimeFormatter fmt) {
        return instant != null ? fmt.format(instant) : "N/A";
    }

    public static TrustChoice prompt(Frame owner, String appletName, JarSignatureInfo sigInfo) {
        UiTheme.installLookAndFeel();
        CertificateTrustDialog dlg = new CertificateTrustDialog(owner, appletName, sigInfo, false);
        dlg.setVisible(true);
        return dlg.choice;
    }

    public static void showDetails(Frame owner, String appletName, JarSignatureInfo sigInfo) {
        UiTheme.installLookAndFeel();
        CertificateTrustDialog dlg = new CertificateTrustDialog(owner, appletName, sigInfo, true);
        dlg.setVisible(true);
    }
}
