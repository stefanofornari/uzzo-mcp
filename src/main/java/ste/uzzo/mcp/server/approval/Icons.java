package ste.uzzo.mcp.server.approval;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.Icon;

/** Small vector icons, drawn here so that the dialog needs no image files and looks sharp at any scale. */
final class Icons {

    private Icons() {
    }

    interface Painter {
        void paint(Graphics2D g, int size, Color color);
    }

    static Icon folder(int size, Color color) {
        return icon(size, color, (g, s, c) -> {
            g.setColor(c);
            g.fill(new RoundRectangle2D.Float(s * 0.08f, s * 0.2f, s * 0.38f, s * 0.2f, s * 0.08f, s * 0.08f));
            g.fill(new RoundRectangle2D.Float(s * 0.08f, s * 0.3f, s * 0.84f, s * 0.56f, s * 0.12f, s * 0.12f));
        });
    }

    static Icon globe(int size, Color color) {
        return icon(size, color, (g, s, c) -> {
            g.setColor(c);
            g.setStroke(new BasicStroke(s * 0.09f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            float m = s * 0.12f;
            float d = s - 2 * m;
            g.draw(new Ellipse2D.Float(m, m, d, d));
            g.draw(new Ellipse2D.Float(s * 0.34f, m, s * 0.32f, d));
            g.draw(new java.awt.geom.Line2D.Float(m, s / 2f, s - m, s / 2f));
        });
    }

    static Icon person(int size, Color color) {
        return icon(size, color, (g, s, c) -> {
            g.setColor(c);
            g.fill(new Ellipse2D.Float(s * 0.34f, s * 0.12f, s * 0.32f, s * 0.32f));
            g.fill(new RoundRectangle2D.Float(s * 0.16f, s * 0.5f, s * 0.68f, s * 0.38f, s * 0.24f, s * 0.24f));
        });
    }

    static Icon shield(int size, Color color) {
        return icon(size, color, (g, s, c) -> {
            Path2D.Float shield = new Path2D.Float();
            shield.moveTo(s * 0.5f, s * 0.06f);
            shield.lineTo(s * 0.88f, s * 0.2f);
            shield.lineTo(s * 0.88f, s * 0.5f);
            shield.curveTo(s * 0.88f, s * 0.74f, s * 0.68f, s * 0.9f, s * 0.5f, s * 0.96f);
            shield.curveTo(s * 0.32f, s * 0.9f, s * 0.12f, s * 0.74f, s * 0.12f, s * 0.5f);
            shield.lineTo(s * 0.12f, s * 0.2f);
            shield.closePath();
            g.setColor(c);
            g.fill(shield);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(s * 0.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Float tick = new Path2D.Float();
            tick.moveTo(s * 0.32f, s * 0.5f);
            tick.lineTo(s * 0.45f, s * 0.63f);
            tick.lineTo(s * 0.68f, s * 0.36f);
            g.draw(tick);
        });
    }

    static Icon warning(int size, Color color) {
        return icon(size, color, (g, s, c) -> {
            Path2D.Float triangle = new Path2D.Float();
            triangle.moveTo(s * 0.5f, s * 0.08f);
            triangle.lineTo(s * 0.94f, s * 0.86f);
            triangle.lineTo(s * 0.06f, s * 0.86f);
            triangle.closePath();
            g.setColor(c);
            g.setStroke(new BasicStroke(s * 0.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(triangle);
            g.fill(new RoundRectangle2D.Float(s * 0.46f, s * 0.34f, s * 0.08f, s * 0.28f, s * 0.06f, s * 0.06f));
            g.fill(new Ellipse2D.Float(s * 0.455f, s * 0.67f, s * 0.09f, s * 0.09f));
        });
    }

    private static Icon icon(int size, Color color, Painter painter) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                    g.translate(x, y);
                    painter.paint(g, size, color);
                } finally {
                    g.dispose();
                }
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
}
