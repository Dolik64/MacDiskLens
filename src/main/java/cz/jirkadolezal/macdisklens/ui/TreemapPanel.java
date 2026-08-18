package cz.jirkadolezal.macdisklens.ui;

import cz.jirkadolezal.macdisklens.model.ScanNode;
import cz.jirkadolezal.macdisklens.util.ByteFormat;

import javax.swing.JPanel;
import javax.swing.ToolTipManager;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

public final class TreemapPanel extends JPanel {
    private final List<Tile> tiles = new ArrayList<>();
    private ScanNode parent;
    private ScanNode selected;
    private Consumer<ScanNode> selectionListener = ignored -> { };
    private Consumer<ScanNode> openListener = ignored -> { };

    public TreemapPanel() {
        setOpaque(true);
        setBackground(new Color(245, 246, 248));
        setToolTipText("");
        ToolTipManager.sharedInstance().registerComponent(this);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                ScanNode node = nodeAt(event.getPoint().x, event.getPoint().y);
                if (node == null) {
                    return;
                }
                setSelectedNode(node);
                selectionListener.accept(node);
                if (event.getClickCount() >= 2 && !node.virtual()) {
                    openListener.accept(node);
                }
            }
        };
        addMouseListener(mouse);
    }

    public void setParentNode(ScanNode parent) {
        this.parent = parent;
        this.selected = null;
        repaint();
    }

    public void setSelectedNode(ScanNode selected) {
        this.selected = selected;
        repaint();
    }

    public void setSelectionListener(Consumer<ScanNode> listener) {
        this.selectionListener = listener == null ? ignored -> { } : listener;
    }

    public void setOpenListener(Consumer<ScanNode> listener) {
        this.openListener = listener == null ? ignored -> { } : listener;
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        ScanNode node = nodeAt(event.getX(), event.getY());
        if (node == null) {
            return null;
        }
        return "<html><b>" + html(node.displayName()) + "</b><br>"
                + ByteFormat.human(node.sizeBytes()) + "<br>"
                + html(node.path().toString())
                + (node.incomplete() ? "<br><b>Výsledek je neúplný</b>" : "")
                + "</html>";
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        tiles.clear();
        if (parent == null || parent.children().isEmpty()) {
            drawEmpty(graphics, "Vyber složku s podadresáři.");
            return;
        }

        List<ScanNode> nodes = parent.children().stream()
                .filter(node -> node.sizeBytes() > 0)
                .sorted(Comparator.comparingLong(ScanNode::sizeBytes).reversed())
                .toList();
        Rectangle area = new Rectangle(8, 8, Math.max(0, getWidth() - 16), Math.max(0, getHeight() - 16));
        layout(nodes, area);

        Graphics2D g2 = (Graphics2D) graphics.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            for (Tile tile : tiles) {
                drawTile(g2, tile);
            }
        } finally {
            g2.dispose();
        }
    }

    private void layout(List<ScanNode> nodes, Rectangle area) {
        if (nodes.isEmpty() || area.width <= 1 || area.height <= 1) {
            return;
        }
        if (nodes.size() == 1) {
            tiles.add(new Tile(nodes.get(0), area));
            return;
        }

        long total = nodes.stream().mapToLong(ScanNode::sizeBytes).sum();
        long half = total / 2;
        long accumulated = 0;
        int split = 1;
        for (int i = 0; i < nodes.size() - 1; i++) {
            accumulated += nodes.get(i).sizeBytes();
            split = i + 1;
            if (accumulated >= half) {
                break;
            }
        }
        long firstTotal = nodes.subList(0, split).stream().mapToLong(ScanNode::sizeBytes).sum();
        double ratio = total == 0 ? 0.5 : (double) firstTotal / total;

        if (area.width >= area.height) {
            int firstWidth = Math.max(1, Math.min(area.width - 1, (int) Math.round(area.width * ratio)));
            layout(nodes.subList(0, split), new Rectangle(area.x, area.y, firstWidth, area.height));
            layout(nodes.subList(split, nodes.size()),
                    new Rectangle(area.x + firstWidth, area.y, area.width - firstWidth, area.height));
        } else {
            int firstHeight = Math.max(1, Math.min(area.height - 1, (int) Math.round(area.height * ratio)));
            layout(nodes.subList(0, split), new Rectangle(area.x, area.y, area.width, firstHeight));
            layout(nodes.subList(split, nodes.size()),
                    new Rectangle(area.x, area.y + firstHeight, area.width, area.height - firstHeight));
        }
    }

    private void drawTile(Graphics2D g2, Tile tile) {
        Rectangle rect = new Rectangle(tile.bounds());
        rect.grow(-2, -2);
        if (rect.width <= 0 || rect.height <= 0) {
            return;
        }

        Color fill = colorFor(tile.node());
        g2.setColor(fill);
        g2.fillRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);
        g2.setColor(tile.node().incomplete() ? new Color(190, 70, 20) : fill.darker());
        g2.setStroke(new BasicStroke(tile.node() == selected ? 3f : 1f));
        g2.drawRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);

        if (rect.width < 55 || rect.height < 32) {
            return;
        }
        g2.setColor(contrastColor(fill));
        FontMetrics metrics = g2.getFontMetrics();
        String name = elide(tile.node().displayName(), metrics, rect.width - 14);
        g2.drawString(name, rect.x + 7, rect.y + metrics.getAscent() + 6);
        if (rect.height >= 50) {
            String size = ByteFormat.human(tile.node().sizeBytes());
            g2.drawString(size, rect.x + 7, rect.y + metrics.getAscent() * 2 + 9);
        }
    }

    private void drawEmpty(Graphics graphics, String message) {
        graphics.setColor(new Color(110, 115, 125));
        FontMetrics metrics = graphics.getFontMetrics();
        graphics.drawString(message, Math.max(12, (getWidth() - metrics.stringWidth(message)) / 2),
                Math.max(24, getHeight() / 2));
    }

    private ScanNode nodeAt(int x, int y) {
        for (int i = tiles.size() - 1; i >= 0; i--) {
            Tile tile = tiles.get(i);
            if (tile.bounds().contains(x, y)) {
                return tile.node();
            }
        }
        return null;
    }

    private Color colorFor(ScanNode node) {
        float hue = Math.floorMod(node.path().toString().hashCode(), 360) / 360f;
        float saturation = node.virtual() ? 0.18f : 0.42f;
        float brightness = node.incomplete() ? 0.88f : 0.93f;
        return Color.getHSBColor(hue, saturation, brightness);
    }

    private Color contrastColor(Color color) {
        double luminance = 0.2126 * color.getRed() + 0.7152 * color.getGreen() + 0.0722 * color.getBlue();
        return luminance < 145 ? Color.WHITE : new Color(35, 38, 45);
    }

    private String elide(String value, FontMetrics metrics, int maxWidth) {
        if (metrics.stringWidth(value) <= maxWidth) {
            return value;
        }
        String suffix = "…";
        int end = value.length();
        while (end > 1 && metrics.stringWidth(value.substring(0, end) + suffix) > maxWidth) {
            end--;
        }
        return value.substring(0, end) + suffix;
    }

    private String html(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private record Tile(ScanNode node, Rectangle bounds) {
    }
}
