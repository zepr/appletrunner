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

import fr.b0x.appletRunner.html.AppletDescriptor;
import fr.b0x.appletRunner.i18n.I18n;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Modal selector displayed when an HTML page embeds multiple applets and neither
 * {@code --applet-index} nor {@code --applet-name} was specified.
 */
public final class AppletChooserDialog extends JDialog {

    private AppletDescriptor selected;

    private AppletChooserDialog(Frame owner, List<AppletDescriptor> applets) {
        super(owner, I18n.get("dialog.chooser.title"), true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(UiTheme.BG_CANVAS);

        root.add(UiTheme.createHeaderBanner(
                VectorIcons.appletList(36, UiTheme.ACCENT_BLUE),
                I18n.get("dialog.chooser.header"),
                I18n.format("dialog.chooser.subtitle", applets.size()),
                UiTheme.ACCENT_BLUE,
                UiTheme.ACCENT_BLUE_BG
        ), BorderLayout.NORTH);

        String[] cols = {
                I18n.get("dialog.chooser.col.index"),
                I18n.get("dialog.chooser.col.code"),
                I18n.get("dialog.chooser.col.name"),
                I18n.get("dialog.chooser.col.archive"),
                I18n.get("dialog.chooser.col.size")
        };

        DefaultTableModel model = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        for (int i = 0; i < applets.size(); i++) {
            AppletDescriptor a = applets.get(i);
            String archives = a.archives().isEmpty()
                    ? "-"
                    : a.archives().stream()
                    .map(u -> {
                        String p = u.getPath();
                        int idx = p.lastIndexOf('/');
                        return idx >= 0 ? p.substring(idx + 1) : p;
                    })
                    .collect(Collectors.joining(", "));
            String size = a.hasValidDimensions()
                    ? a.width() + "×" + a.height()
                    : I18n.get("dialog.chooser.size.unspecified");
            model.addRow(new Object[]{i, a.code(), a.name() != null ? a.name() : "-", archives, size});
        }

        JTable table = new JTable(model);
        table.setFont(UiTheme.FONT_BODY);
        table.setRowHeight(28);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setFont(UiTheme.FONT_BODY_BOLD);
        table.getColumnModel().getColumn(0).setMaxWidth(45);
        if (!applets.isEmpty()) {
            table.setRowSelectionInterval(0, 0);
        }

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.getSelectedRow() >= 0) {
                    selected = applets.get(table.getSelectedRow());
                    dispose();
                }
            }
        });

        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.setBorder(new EmptyBorder(14, 18, 14, 18));
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE));
        scroll.setPreferredSize(new Dimension(600, 180));
        center.add(scroll, BorderLayout.CENTER);
        root.add(center, BorderLayout.CENTER);

        JPanel footer = UiTheme.createFooterPanel();
        JPanel btns = new JPanel();
        btns.setOpaque(false);
        btns.setLayout(new BoxLayout(btns, BoxLayout.X_AXIS));

        JButton cancelBtn = UiTheme.createSecondaryButton(I18n.get("dialog.chooser.cancel"));
        cancelBtn.addActionListener(e -> {
            selected = null;
            dispose();
        });
        JButton okBtn = UiTheme.createPrimaryButton(I18n.get("dialog.chooser.ok"), UiTheme.ACCENT_BLUE);
        okBtn.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row >= 0 && row < applets.size()) {
                selected = applets.get(row);
            }
            dispose();
        });

        btns.add(cancelBtn);
        btns.add(Box.createHorizontalStrut(8));
        btns.add(okBtn);
        footer.add(btns, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(okBtn);
        getRootPane().registerKeyboardAction(
                e -> {
                    selected = null;
                    dispose();
                },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        pack();
        Dimension finalSize = UiTheme.ensureMinSize(getSize(), 640, 360);
        setMinimumSize(finalSize);
        setSize(finalSize);
        setLocationRelativeTo(owner);
    }

    public static Optional<AppletDescriptor> choose(Frame owner, List<AppletDescriptor> applets) {
        UiTheme.installLookAndFeel();
        AppletChooserDialog dlg = new AppletChooserDialog(owner, applets);
        dlg.setVisible(true);
        return Optional.ofNullable(dlg.selected);
    }
}
