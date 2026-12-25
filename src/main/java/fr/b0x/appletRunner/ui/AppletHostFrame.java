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

import fr.b0x.appletRunner.compat.applet.CompatApplet;
import fr.b0x.appletRunner.compat.runtime.DefaultAppletContext;
import fr.b0x.appletRunner.compat.runtime.DefaultAppletStub;
import fr.b0x.appletRunner.html.AppletDescriptor;
import fr.b0x.appletRunner.i18n.I18n;
import fr.b0x.appletRunner.security.SecurityCategory;
import fr.b0x.appletRunner.security.SecurityGate;
import fr.b0x.appletRunner.security.SecurityMode;
import fr.b0x.appletRunner.security.SecurityPolicy;
import fr.b0x.appletRunner.security.SecurityRequest;
import fr.b0x.appletRunner.security.cert.JarSignatureInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Main Swing host frame rendering the running {@link CompatApplet} / {@code CompatJApplet}
 * with exact HTML/user-specified viewport dimensions, lifecycle controls, status bar,
 * certificate viewer, and security audit log.
 */
public final class AppletHostFrame extends JFrame {

    private static final Logger LOG = LoggerFactory.getLogger(AppletHostFrame.class);

    private final AppletDescriptor descriptor;
    private final CompatApplet applet;
    private final DefaultAppletStub stub;
    private final SecurityPolicy securityPolicy;
    private final JarSignatureInfo signatureInfo;
    private final Runnable onShutdown;

    private final JPanel viewportPanel;
    private final JLabel statusLabel;
    private final JPanel badgesPanel;
    private volatile boolean running;

    public AppletHostFrame(
            AppletDescriptor descriptor,
            CompatApplet applet,
            SecurityPolicy securityPolicy,
            JarSignatureInfo signatureInfo,
            Runnable onShutdown) {
        super(I18n.get("app.title") + " — " + descriptor.displayName());
        this.descriptor = descriptor;
        this.applet = applet;
        this.securityPolicy = securityPolicy;
        this.signatureInfo = signatureInfo;
        this.onShutdown = onShutdown;

        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        int width = descriptor.width() != null ? descriptor.width() : 800;
        int height = descriptor.height() != null ? descriptor.height() : 600;

        this.statusLabel = new JLabel(I18n.format("frame.status.ready", descriptor.code()));
        this.statusLabel.setFont(UiTheme.FONT_SMALL);
        this.statusLabel.setForeground(UiTheme.TEXT_SECONDARY);

        this.badgesPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        this.badgesPanel.setOpaque(false);

        DefaultAppletContext context = new DefaultAppletContext(
                msg -> SwingUtilities.invokeLater(() -> statusLabel.setText(msg)),
                (url, target) -> handleShowDocument(url, target),
                applet.getClass().getClassLoader(),
                descriptor.codeBase()
        );
        context.registerApplet(descriptor.name(), applet);

        this.stub = new DefaultAppletStub(
                descriptor.documentBase(),
                descriptor.codeBase(),
                descriptor.parameters(),
                context,
                (w, h) -> SwingUtilities.invokeLater(() -> resizeViewport(w, h))
        );
        this.applet.setStub(stub);
        // Prevent premature paint() before init() completes (e.g. offscreen buffers allocated in init())
        this.applet.setReadyForPaint(false);
        this.applet.setPreferredSize(new Dimension(width, height));
        this.applet.setSize(width, height);

        // Menu bar
        setJMenuBar(buildMenuBar());

        // Exact viewport container
        this.viewportPanel = new JPanel(new BorderLayout());
        this.viewportPanel.setPreferredSize(new Dimension(width, height));
        this.viewportPanel.setBackground(Color.WHITE);
        this.viewportPanel.add(applet, BorderLayout.CENTER);

        // Status bar
        JPanel statusBar = new JPanel(new BorderLayout(10, 0));
        statusBar.setBackground(UiTheme.BG_SURFACE);
        statusBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_LIGHT),
                new EmptyBorder(5, 10, 5, 10)
        ));
        statusBar.add(statusLabel, BorderLayout.CENTER);
        statusBar.add(badgesPanel, BorderLayout.EAST);
        refreshStatusBadges();

        securityPolicy.addStateListener(() -> SwingUtilities.invokeLater(this::refreshStatusBadges));

        JPanel root = new JPanel(new BorderLayout());
        root.add(viewportPanel, BorderLayout.CENTER);
        root.add(statusBar, BorderLayout.SOUTH);
        setContentPane(root);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdownAndClose();
            }
        });

        pack();
        setLocationRelativeTo(null);
    }

    private JMenuBar buildMenuBar() {
        JMenuBar menuBar = new JMenuBar();
        JMenu appletMenu = new JMenu(I18n.get("frame.menu.applet"));

        JMenuItem restartItem = new JMenuItem(I18n.get("frame.menu.restart"));
        restartItem.addActionListener(e -> restartApplet());
        appletMenu.add(restartItem);

        if (signatureInfo != null && signatureInfo.isSigned()) {
            JMenuItem certItem = new JMenuItem(I18n.get("frame.menu.cert"));
            certItem.addActionListener(e -> CertificateTrustDialog.showDetails(this, descriptor.displayName(), signatureInfo));
            appletMenu.add(certItem);
        }

        JMenuItem auditItem = new JMenuItem(I18n.get("frame.menu.audit"));
        auditItem.addActionListener(e -> showSecurityAuditDialog());
        appletMenu.add(auditItem);

        appletMenu.addSeparator();

        JMenuItem quitItem = new JMenuItem(I18n.get("frame.menu.quit"));
        quitItem.addActionListener(e -> shutdownAndClose());
        appletMenu.add(quitItem);

        menuBar.add(appletMenu);
        return menuBar;
    }

    private void refreshStatusBadges() {
        badgesPanel.removeAll();

        if (signatureInfo != null) {
            Color fg;
            Color bg;
            switch (signatureInfo.status()) {
                case SIGNED_VALID -> {
                    fg = UiTheme.ACCENT_GREEN;
                    bg = UiTheme.ACCENT_GREEN_BG;
                }
                case SIGNED_EXPIRED, SIGNED_NOT_YET_VALID -> {
                    fg = UiTheme.ACCENT_AMBER;
                    bg = UiTheme.ACCENT_AMBER_BG;
                }
                case INVALID_SIGNATURE -> {
                    fg = UiTheme.ACCENT_RED;
                    bg = UiTheme.ACCENT_RED_BG;
                }
                default -> {
                    fg = UiTheme.TEXT_MUTED;
                    bg = UiTheme.BG_SUBTLE;
                }
            }
            JLabel sigBadge = UiTheme.createBadge(I18n.get("frame.sig." + signatureInfo.status().name()), fg, bg);
            if (signatureInfo.isSigned()) {
                sigBadge.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                sigBadge.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        CertificateTrustDialog.showDetails(AppletHostFrame.this, descriptor.displayName(), signatureInfo);
                    }
                });
            }
            badgesPanel.add(sigBadge);
        }

        SecurityMode mode = securityPolicy.effectiveMode();
        Color modeFg = switch (mode) {
            case TRUST -> UiTheme.ACCENT_GREEN;
            case INTERACTIVE -> UiTheme.ACCENT_BLUE;
            case NO_TRUST -> UiTheme.ACCENT_RED;
        };
        Color modeBg = switch (mode) {
            case TRUST -> UiTheme.ACCENT_GREEN_BG;
            case INTERACTIVE -> UiTheme.ACCENT_BLUE_BG;
            case NO_TRUST -> UiTheme.ACCENT_RED_BG;
        };
        JLabel secBadge = UiTheme.createBadge(I18n.get("security.mode." + mode.name()), modeFg, modeBg);
        secBadge.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        secBadge.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                showSecurityAuditDialog();
            }
        });
        badgesPanel.add(secBadge);

        badgesPanel.revalidate();
        badgesPanel.repaint();
    }

    public void startApplet() {
        int width = descriptor.width() != null ? descriptor.width() : 800;
        int height = descriptor.height() != null ? descriptor.height() : 600;
        try {
            if (applet.getParent() != viewportPanel) {
                viewportPanel.removeAll();
                viewportPanel.add(applet, BorderLayout.CENTER);
            }
            applet.setReadyForPaint(false);
            applet.setPreferredSize(new Dimension(width, height));
            applet.setSize(width, height);
            doLayout();

            stub.setActive(true);
            LOG.info("Calling applet.init() on {}", descriptor.code());
            applet.init();

            // Only allow painting and display the frame after init() has completed cleanly
            applet.setReadyForPaint(true);
            validate();
            if (!isVisible()) {
                setVisible(true);
            }

            LOG.info("Calling applet.start() on {}", descriptor.code());
            applet.start();
            running = true;
            applet.repaint();
            Dimension d = viewportPanel.getSize();
            statusLabel.setText(I18n.format("frame.status.running", d.width, d.height));
        } catch (Throwable t) {
            LOG.error("Error starting applet {}", descriptor.code(), t);
            applet.setReadyForPaint(false);
            stub.setActive(false);
            viewportPanel.removeAll();
            JLabel errLabel = new JLabel(
                    "<html><div style='text-align:center;color:#B91C1C;padding:16px'><b>"
                            + I18n.get("frame.error.title") + "</b><br><br>"
                            + t.getClass().getSimpleName() + ": " + (t.getMessage() != null ? t.getMessage() : "")
                            + "</div></html>",
                    JLabel.CENTER
            );
            errLabel.setFont(UiTheme.FONT_BODY);
            viewportPanel.add(errLabel, BorderLayout.CENTER);
            viewportPanel.revalidate();
            viewportPanel.repaint();
            if (!isVisible()) {
                setVisible(true);
            }
            JOptionPane.showMessageDialog(
                    this,
                    t.getClass().getSimpleName() + ": " + t.getMessage(),
                    I18n.get("frame.error.title"),
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void restartApplet() {
        stopAndDestroyApplet();
        startApplet();
    }

    private void stopAndDestroyApplet() {
        if (!running) {
            return;
        }
        running = false;
        applet.setReadyForPaint(false);
        try {
            LOG.info("Calling applet.stop()");
            applet.stop();
        } catch (Throwable t) {
            LOG.warn("Exception during applet.stop(): {}", t.getMessage());
        }
        stub.setActive(false);
        try {
            LOG.info("Calling applet.destroy()");
            applet.destroy();
        } catch (Throwable t) {
            LOG.warn("Exception during applet.destroy(): {}", t.getMessage());
        }
        statusLabel.setText(I18n.get("frame.status.stopped"));
    }

    private void shutdownAndClose() {
        stopAndDestroyApplet();
        dispose();
        if (onShutdown != null) {
            onShutdown.run();
        }
        System.exit(0);
    }

    private void resizeViewport(int width, int height) {
        if (width > 0 && height > 0) {
            viewportPanel.setPreferredSize(new Dimension(width, height));
            pack();
        }
    }

    private void handleShowDocument(java.net.URL url, String target) {
        if (url == null) {
            return;
        }
        SecurityGate.check(SecurityCategory.PROCESS_EXEC, "AppletContext.showDocument", url.toExternalForm());
        LOG.info("Opening document URL from applet: {} (target={})", url, target);
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            try {
                Desktop.getDesktop().browse(url.toURI());
            } catch (Exception e) {
                LOG.warn("Failed to open browser for {}: {}", url, e.getMessage());
            }
        }
    }

    private void showSecurityAuditDialog() {
        JDialog dlg = new JDialog(this, I18n.get("frame.audit.title"), true);
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(UiTheme.BG_CANVAS);
        root.setBorder(new EmptyBorder(12, 14, 12, 14));

        List<SecurityRequest.AuditEntry> entries = securityPolicy.getAuditLog();
        if (entries.isEmpty()) {
            JLabel empty = new JLabel(I18n.get("frame.audit.empty"), JLabel.CENTER);
            empty.setFont(UiTheme.FONT_BODY);
            empty.setForeground(UiTheme.TEXT_SECONDARY);
            empty.setPreferredSize(new Dimension(480, 120));
            root.add(empty, BorderLayout.CENTER);
        } else {
            String[] cols = {
                    I18n.get("frame.audit.col.time"),
                    I18n.get("frame.audit.col.decision"),
                    I18n.get("frame.audit.col.category"),
                    I18n.get("frame.audit.col.target"),
                    I18n.get("frame.audit.col.caller")
            };
            DefaultTableModel model = new DefaultTableModel(cols, 0) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };
            DateTimeFormatter tf = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
            for (SecurityRequest.AuditEntry e : entries) {
                model.addRow(new Object[]{
                        tf.format(e.timestamp()),
                        e.decision(),
                        e.request().category().displayName(),
                        e.request().target(),
                        e.request().caller()
                });
            }
            JTable table = new JTable(model);
            table.setFont(UiTheme.FONT_SMALL);
            table.setRowHeight(24);
            JScrollPane scroll = new JScrollPane(table);
            scroll.setPreferredSize(new Dimension(700, 260));
            root.add(scroll, BorderLayout.CENTER);
        }

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        footer.setOpaque(false);
        var closeBtn = UiTheme.createPrimaryButton(I18n.get("dialog.cert.btn.close"), UiTheme.ACCENT_BLUE);
        closeBtn.addActionListener(e -> dlg.dispose());
        footer.add(closeBtn);
        root.add(footer, BorderLayout.SOUTH);

        dlg.setContentPane(root);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }
}
