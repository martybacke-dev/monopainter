package io.github.mpdairy.monopaint;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Pure-Java SVG vector importer and exporter for {@link CustomShape}.
 *
 * <p>Imports {@code <path>}, {@code <rect>}, {@code <circle>}, {@code <ellipse>},
 * {@code <polygon>}, {@code <polyline>}, and {@code <line>} elements (with nested
 * {@code <g>} transforms) directly into normalized {@code [0..1] x [0..1]} cubic-Bézier
 * path commands ({@code M}, {@code L}, {@code C}, {@code Z}) with zero rasterization loss.</p>
 */
final class SvgCodec {
    private static final double KAPPA = 0.5522847498307936; // 4*(sqrt(2)-1)/3
    private static final Pattern TRANSFORM_PATTERN = Pattern.compile("([a-zA-Z]+)\\s*\\(([^)]*)\\)");

    static final class ParsedSvg {
        final float aspect;
        final String pathData;

        ParsedSvg(float aspect, String pathData) {
            this.aspect = aspect;
            this.pathData = pathData;
        }
    }

    /** A single absolute path command in SVG user space: M, L, C, or Z. */
    private static final class Cmd {
        final char type; // 'M', 'L', 'C', 'Z'
        final double[] v; // 2 for M/L, 6 for C, 0 for Z
        Cmd(char type, double... v) { this.type = type; this.v = v; }
    }

    private SvgCodec() { }

    /** Parses an SVG stream into a normalized {@link ParsedSvg}, or returns null if empty/invalid. */
    static ParsedSvg parse(InputStream in) throws IOException {
        if (in == null) return null;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            try {
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            } catch (Exception ignored) { }
            try {
                factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
                factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            } catch (Exception ignored) { }
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(in);
            Element root = doc.getDocumentElement();
            if (root == null) return null;

            List<Cmd> cmds = new ArrayList<>();
            double[] identity = {1, 0, 0, 1, 0, 0};
            collectElement(root, identity, cmds);
            if (cmds.isEmpty()) return null;

            return normalize(cmds);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Invalid SVG: " + e.getMessage(), e);
        }
    }

    /** Convenience overload for parsing an SVG string (used in unit tests). */
    static ParsedSvg parse(String svgXml) throws IOException {
        if (svgXml == null || svgXml.trim().isEmpty()) return null;
        return parse(new ByteArrayInputStream(svgXml.getBytes(StandardCharsets.UTF_8)));
    }

    /** Exports a vector {@link CustomShape} to a standalone portable SVG document string. */
    static String toSvg(CustomShape shape) {
        if (shape == null || shape.kind != CustomShape.Kind.VECTOR) return null;
        float aspect = shape.aspect > 0f ? shape.aspect : 1f;
        float w, h;
        if (aspect >= 1f) {
            w = 1000f;
            h = Math.max(1f, Math.round(1000f / aspect * 100f) / 100f);
        } else {
            h = 1000f;
            w = Math.max(1f, Math.round(1000f * aspect * 100f) / 100f);
        }
        String normPath = shape.effectivePathData();
        if (normPath == null || normPath.isEmpty()) return null;
        String scaledPath = scaleNormalizedPath(normPath, w, h);

        StringBuilder sb = new StringBuilder(scaledPath.length() + 256);
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ")
                .append(fmt(w)).append(' ').append(fmt(h))
                .append("\" width=\"").append(fmt(w))
                .append("\" height=\"").append(fmt(h)).append("\">\n");
        sb.append("  <path fill=\"#000000\" fill-rule=\"evenodd\" d=\"").append(scaledPath).append("\"/>\n");
        sb.append("</svg>\n");
        return sb.toString();
    }

    /** Scales a normalized {@code [0..1]} path string ({@code M/L/C/Z}) into {@code [0..w] x [0..h]}. */
    static String scaleNormalizedPath(String normPath, float w, float h) {
        StringBuilder sb = new StringBuilder(normPath.length() + 64);
        PathTokenizer tok = new PathTokenizer(normPath);
        while (tok.hasMore()) {
            char c = tok.nextCommand();
            if (c == 0) break;
            if (sb.length() > 0) sb.append(' ');
            if (c == 'Z' || c == 'z') {
                sb.append('Z');
            } else if (c == 'M' || c == 'L') {
                double x = tok.nextNumber() * w;
                double y = tok.nextNumber() * h;
                sb.append(c).append(fmt(x)).append(' ').append(fmt(y));
            } else if (c == 'C') {
                double x1 = tok.nextNumber() * w, y1 = tok.nextNumber() * h;
                double x2 = tok.nextNumber() * w, y2 = tok.nextNumber() * h;
                double x = tok.nextNumber() * w, y = tok.nextNumber() * h;
                sb.append('C')
                        .append(fmt(x1)).append(' ').append(fmt(y1)).append(' ')
                        .append(fmt(x2)).append(' ').append(fmt(y2)).append(' ')
                        .append(fmt(x)).append(' ').append(fmt(y));
            }
        }
        return sb.toString();
    }

    private static void collectElement(Element el, double[] parentMatrix, List<Cmd> out) {
        String tag = el.getTagName();
        int colon = tag.indexOf(':');
        if (colon >= 0) tag = tag.substring(colon + 1);
        tag = tag.toLowerCase(Locale.ROOT);

        if ("defs".equals(tag) || "clippath".equals(tag) || "mask".equals(tag)
                || "symbol".equals(tag) || "title".equals(tag) || "desc".equals(tag)
                || "metadata".equals(tag) || "style".equals(tag)) {
            return;
        }
        if ("none".equalsIgnoreCase(el.getAttribute("display").trim())
                || "hidden".equalsIgnoreCase(el.getAttribute("visibility").trim())) {
            return;
        }

        double[] m = parentMatrix;
        String tf = el.getAttribute("transform");
        if (tf != null && !tf.trim().isEmpty()) {
            m = multiply(parentMatrix, parseTransform(tf));
        }

        switch (tag) {
            case "path":
                parsePathData(el.getAttribute("d"), m, out);
                break;
            case "rect":
                addRect(el, m, out);
                break;
            case "circle":
                addEllipse(attrNum(el, "cx", 0), attrNum(el, "cy", 0),
                        attrNum(el, "r", 0), attrNum(el, "r", 0), m, out);
                break;
            case "ellipse":
                addEllipse(attrNum(el, "cx", 0), attrNum(el, "cy", 0),
                        attrNum(el, "rx", 0), attrNum(el, "ry", 0), m, out);
                break;
            case "polygon":
                addPoly(el.getAttribute("points"), true, m, out);
                break;
            case "polyline":
                addPoly(el.getAttribute("points"), false, m, out);
                break;
            case "line": {
                double x1 = attrNum(el, "x1", 0), y1 = attrNum(el, "y1", 0);
                double x2 = attrNum(el, "x2", 0), y2 = attrNum(el, "y2", 0);
                emitMove(out, m, x1, y1);
                emitLine(out, m, x2, y2);
                break;
            }
            default:
                NodeList children = el.getChildNodes();
                for (int i = 0; i < children.getLength(); i++) {
                    Node n = children.item(i);
                    if (n instanceof Element) collectElement((Element) n, m, out);
                }
                break;
        }
    }

    private static void addRect(Element el, double[] m, List<Cmd> out) {
        double x = attrNum(el, "x", 0);
        double y = attrNum(el, "y", 0);
        double w = attrNum(el, "width", 0);
        double h = attrNum(el, "height", 0);
        if (w <= 0 || h <= 0) return;
        double rx = attrNum(el, "rx", -1);
        double ry = attrNum(el, "ry", -1);
        if (rx < 0 && ry < 0) { rx = 0; ry = 0; }
        else if (rx < 0) rx = ry;
        else if (ry < 0) ry = rx;
        rx = Math.min(rx, w * 0.5);
        ry = Math.min(ry, h * 0.5);

        if (rx <= 1e-6 || ry <= 1e-6) {
            emitMove(out, m, x, y);
            emitLine(out, m, x + w, y);
            emitLine(out, m, x + w, y + h);
            emitLine(out, m, x, y + h);
            out.add(new Cmd('Z'));
        } else {
            double kx = rx * KAPPA, ky = ry * KAPPA;
            emitMove(out, m, x + rx, y);
            emitLine(out, m, x + w - rx, y);
            emitCubic(out, m, x + w - rx + kx, y, x + w, y + ry - ky, x + w, y + ry);
            emitLine(out, m, x + w, y + h - ry);
            emitCubic(out, m, x + w, y + h - ry + ky, x + w - rx + kx, y + h, x + w - rx, y + h);
            emitLine(out, m, x + rx, y + h);
            emitCubic(out, m, x + rx - kx, y + h, x, y + h - ry + ky, x, y + h - ry);
            emitLine(out, m, x, y + ry);
            emitCubic(out, m, x, y + ry - ky, x + rx - kx, y, x + rx, y);
            out.add(new Cmd('Z'));
        }
    }

    private static void addEllipse(double cx, double cy, double rx, double ry, double[] m, List<Cmd> out) {
        if (rx <= 0 || ry <= 0) return;
        double kx = rx * KAPPA, ky = ry * KAPPA;
        emitMove(out, m, cx + rx, cy);
        emitCubic(out, m, cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry);
        emitCubic(out, m, cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy);
        emitCubic(out, m, cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry);
        emitCubic(out, m, cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy);
        out.add(new Cmd('Z'));
    }

    private static void addPoly(String pointsStr, boolean close, double[] m, List<Cmd> out) {
        if (pointsStr == null || pointsStr.trim().isEmpty()) return;
        PathTokenizer tok = new PathTokenizer(pointsStr);
        boolean first = true;
        while (tok.hasNumber()) {
            double x = tok.nextNumber();
            if (!tok.hasNumber()) break;
            double y = tok.nextNumber();
            if (first) {
                emitMove(out, m, x, y);
                first = false;
            } else {
                emitLine(out, m, x, y);
            }
        }
        if (!first && close) out.add(new Cmd('Z'));
    }

    private static void parsePathData(String d, double[] m, List<Cmd> out) {
        if (d == null || d.trim().isEmpty()) return;
        PathTokenizer tok = new PathTokenizer(d);
        double cx = 0, cy = 0;
        double sx = 0, sy = 0;
        double lastCtrlX = 0, lastCtrlY = 0;
        char lastCmd = 0;

        while (tok.hasMore()) {
            char cmd = tok.peekIsCommand() ? tok.nextCommand() : implicitCommand(lastCmd);
            if (cmd == 0) break;
            switch (cmd) {
                case 'M':
                case 'm': {
                    double x = tok.nextNumber(), y = tok.nextNumber();
                    if (cmd == 'm') { x += cx; y += cy; }
                    cx = sx = x;
                    cy = sy = y;
                    emitMove(out, m, cx, cy);
                    lastCtrlX = cx; lastCtrlY = cy;
                    lastCmd = cmd;
                    break;
                }
                case 'L':
                case 'l': {
                    double x = tok.nextNumber(), y = tok.nextNumber();
                    if (cmd == 'l') { x += cx; y += cy; }
                    cx = x; cy = y;
                    emitLine(out, m, cx, cy);
                    lastCtrlX = cx; lastCtrlY = cy;
                    lastCmd = cmd;
                    break;
                }
                case 'H':
                case 'h': {
                    double x = tok.nextNumber();
                    cx = (cmd == 'h') ? cx + x : x;
                    emitLine(out, m, cx, cy);
                    lastCtrlX = cx; lastCtrlY = cy;
                    lastCmd = cmd;
                    break;
                }
                case 'V':
                case 'v': {
                    double y = tok.nextNumber();
                    cy = (cmd == 'v') ? cy + y : y;
                    emitLine(out, m, cx, cy);
                    lastCtrlX = cx; lastCtrlY = cy;
                    lastCmd = cmd;
                    break;
                }
                case 'C':
                case 'c': {
                    double x1 = tok.nextNumber(), y1 = tok.nextNumber();
                    double x2 = tok.nextNumber(), y2 = tok.nextNumber();
                    double x = tok.nextNumber(), y = tok.nextNumber();
                    if (cmd == 'c') {
                        x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy;
                    }
                    emitCubic(out, m, x1, y1, x2, y2, x, y);
                    lastCtrlX = x2; lastCtrlY = y2;
                    cx = x; cy = y;
                    lastCmd = cmd;
                    break;
                }
                case 'S':
                case 's': {
                    double x1 = (lastCmd == 'C' || lastCmd == 'c' || lastCmd == 'S' || lastCmd == 's')
                            ? 2 * cx - lastCtrlX : cx;
                    double y1 = (lastCmd == 'C' || lastCmd == 'c' || lastCmd == 'S' || lastCmd == 's')
                            ? 2 * cy - lastCtrlY : cy;
                    double x2 = tok.nextNumber(), y2 = tok.nextNumber();
                    double x = tok.nextNumber(), y = tok.nextNumber();
                    if (cmd == 's') { x2 += cx; y2 += cy; x += cx; y += cy; }
                    emitCubic(out, m, x1, y1, x2, y2, x, y);
                    lastCtrlX = x2; lastCtrlY = y2;
                    cx = x; cy = y;
                    lastCmd = cmd;
                    break;
                }
                case 'Q':
                case 'q': {
                    double qx = tok.nextNumber(), qy = tok.nextNumber();
                    double x = tok.nextNumber(), y = tok.nextNumber();
                    if (cmd == 'q') { qx += cx; qy += cy; x += cx; y += cy; }
                    double x1 = cx + (2.0 / 3.0) * (qx - cx);
                    double y1 = cy + (2.0 / 3.0) * (qy - cy);
                    double x2 = x + (2.0 / 3.0) * (qx - x);
                    double y2 = y + (2.0 / 3.0) * (qy - y);
                    emitCubic(out, m, x1, y1, x2, y2, x, y);
                    lastCtrlX = qx; lastCtrlY = qy;
                    cx = x; cy = y;
                    lastCmd = cmd;
                    break;
                }
                case 'T':
                case 't': {
                    double qx = (lastCmd == 'Q' || lastCmd == 'q' || lastCmd == 'T' || lastCmd == 't')
                            ? 2 * cx - lastCtrlX : cx;
                    double qy = (lastCmd == 'Q' || lastCmd == 'q' || lastCmd == 'T' || lastCmd == 't')
                            ? 2 * cy - lastCtrlY : cy;
                    double x = tok.nextNumber(), y = tok.nextNumber();
                    if (cmd == 't') { x += cx; y += cy; }
                    double x1 = cx + (2.0 / 3.0) * (qx - cx);
                    double y1 = cy + (2.0 / 3.0) * (qy - cy);
                    double x2 = x + (2.0 / 3.0) * (qx - x);
                    double y2 = y + (2.0 / 3.0) * (qy - y);
                    emitCubic(out, m, x1, y1, x2, y2, x, y);
                    lastCtrlX = qx; lastCtrlY = qy;
                    cx = x; cy = y;
                    lastCmd = cmd;
                    break;
                }
                case 'A':
                case 'a': {
                    double rx = tok.nextNumber(), ry = tok.nextNumber();
                    double rot = tok.nextNumber();
                    boolean largeArc = tok.nextFlag();
                    boolean sweep = tok.nextFlag();
                    double x = tok.nextNumber(), y = tok.nextNumber();
                    if (cmd == 'a') { x += cx; y += cy; }
                    arcToCubics(cx, cy, rx, ry, rot, largeArc, sweep, x, y, m, out);
                    cx = x; cy = y;
                    lastCtrlX = cx; lastCtrlY = cy;
                    lastCmd = cmd;
                    break;
                }
                case 'Z':
                case 'z': {
                    out.add(new Cmd('Z'));
                    cx = sx; cy = sy;
                    lastCtrlX = cx; lastCtrlY = cy;
                    lastCmd = cmd;
                    break;
                }
                default:
                    return;
            }
        }
    }

    private static char implicitCommand(char last) {
        if (last == 'M') return 'L';
        if (last == 'm') return 'l';
        if (last == 'Z' || last == 'z' || last == 0) return 0;
        return last;
    }

    /** W3C SVG 1.1 F.6.5/F.6.6 elliptical arc to cubic Bézier conversion. */
    private static void arcToCubics(double x0, double y0, double rxIn, double ryIn,
                                    double xAxisRotDeg, boolean largeArc, boolean sweep,
                                    double x, double y, double[] m, List<Cmd> out) {
        if (Math.hypot(x - x0, y - y0) < 1e-7) return;
        double rx = Math.abs(rxIn), ry = Math.abs(ryIn);
        if (rx < 1e-7 || ry < 1e-7) {
            emitLine(out, m, x, y);
            return;
        }
        double phi = Math.toRadians(xAxisRotDeg % 360.0);
        double cosPhi = Math.cos(phi), sinPhi = Math.sin(phi);
        double dx2 = (x0 - x) * 0.5, dy2 = (y0 - y) * 0.5;
        double x1p = cosPhi * dx2 + sinPhi * dy2;
        double y1p = -sinPhi * dx2 + cosPhi * dy2;

        double lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry);
        if (lambda > 1.0) {
            double s = Math.sqrt(lambda);
            rx *= s;
            ry *= s;
        }
        double rx2 = rx * rx, ry2 = ry * ry;
        double x1p2 = x1p * x1p, y1p2 = y1p * y1p;
        double num = Math.max(0.0, rx2 * ry2 - rx2 * y1p2 - ry2 * x1p2);
        double den = rx2 * y1p2 + ry2 * x1p2;
        double coef = (den > 1e-12) ? Math.sqrt(num / den) : 0.0;
        if (largeArc == sweep) coef = -coef;
        double cxp = coef * (rx * y1p / ry);
        double cyp = coef * (-ry * x1p / rx);

        double cx = cosPhi * cxp - sinPhi * cyp + (x0 + x) * 0.5;
        double cy = sinPhi * cxp + cosPhi * cyp + (y0 + y) * 0.5;

        double ux = (x1p - cxp) / rx, uy = (y1p - cyp) / ry;
        double vx = (-x1p - cxp) / rx, vy = (-y1p - cyp) / ry;
        double theta1 = vectorAngle(1, 0, ux, uy);
        double dTheta = vectorAngle(ux, uy, vx, vy);
        if (!sweep && dTheta > 0) dTheta -= 2 * Math.PI;
        else if (sweep && dTheta < 0) dTheta += 2 * Math.PI;

        int segs = Math.max(1, (int) Math.ceil(Math.abs(dTheta) / (Math.PI * 0.5)));
        double delta = dTheta / segs;
        double t = (4.0 / 3.0) * Math.tan(delta * 0.25);

        for (int i = 0; i < segs; i++) {
            double a1 = theta1 + i * delta;
            double a2 = a1 + delta;
            double cos1 = Math.cos(a1), sin1 = Math.sin(a1);
            double cos2 = Math.cos(a2), sin2 = Math.sin(a2);

            double p1x = cos1 - t * sin1, p1y = sin1 + t * cos1;
            double p2x = cos2 + t * sin2, p2y = sin2 - t * cos2;

            double ex1 = cx + cosPhi * rx * p1x - sinPhi * ry * p1y;
            double ey1 = cy + sinPhi * rx * p1x + cosPhi * ry * p1y;
            double ex2 = cx + cosPhi * rx * p2x - sinPhi * ry * p2y;
            double ey2 = cy + sinPhi * rx * p2x + cosPhi * ry * p2y;
            double ex = (i == segs - 1) ? x : (cx + cosPhi * rx * cos2 - sinPhi * ry * sin2);
            double ey = (i == segs - 1) ? y : (cy + sinPhi * rx * cos2 + cosPhi * ry * sin2);
            emitCubic(out, m, ex1, ey1, ex2, ey2, ex, ey);
        }
    }

    private static double vectorAngle(double ux, double uy, double vx, double vy) {
        double dot = ux * vx + uy * vy;
        double len = Math.hypot(ux, uy) * Math.hypot(vx, vy);
        double c = (len > 1e-12) ? Math.max(-1.0, Math.min(1.0, dot / len)) : 1.0;
        double ang = Math.acos(c);
        return (ux * vy - uy * vx < 0) ? -ang : ang;
    }

    private static ParsedSvg normalize(List<Cmd> cmds) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        double curX = 0, curY = 0;

        for (Cmd c : cmds) {
            if (c.type == 'M' || c.type == 'L') {
                double x = c.v[0], y = c.v[1];
                if (x < minX) minX = x; if (x > maxX) maxX = x;
                if (y < minY) minY = y; if (y > maxY) maxY = y;
                curX = x; curY = y;
            } else if (c.type == 'C') {
                double x0 = curX, y0 = curY;
                double x1 = c.v[0], y1 = c.v[1], x2 = c.v[2], y2 = c.v[3], x3 = c.v[4], y3 = c.v[5];
                for (int s = 1; s <= 8; s++) {
                    double t = s / 8.0, mt = 1.0 - t;
                    double px = mt * mt * mt * x0 + 3 * mt * mt * t * x1 + 3 * mt * t * t * x2 + t * t * t * x3;
                    double py = mt * mt * mt * y0 + 3 * mt * mt * t * y1 + 3 * mt * t * t * y2 + t * t * t * y3;
                    if (px < minX) minX = px; if (px > maxX) maxX = px;
                    if (py < minY) minY = py; if (py > maxY) maxY = py;
                }
                curX = x3; curY = y3;
            }
        }
        if (minX >= maxX && minY >= maxY) return null;
        double spanX = Math.max(1e-5, maxX - minX);
        double spanY = Math.max(1e-5, maxY - minY);
        float aspect = (float) (spanX / spanY);

        StringBuilder sb = new StringBuilder(cmds.size() * 24);
        for (Cmd c : cmds) {
            if (sb.length() > 0) sb.append(' ');
            if (c.type == 'Z') {
                sb.append('Z');
            } else if (c.type == 'M' || c.type == 'L') {
                sb.append(c.type)
                        .append(fmtNorm((c.v[0] - minX) / spanX)).append(' ')
                        .append(fmtNorm((c.v[1] - minY) / spanY));
            } else if (c.type == 'C') {
                sb.append('C')
                        .append(fmtNorm((c.v[0] - minX) / spanX)).append(' ')
                        .append(fmtNorm((c.v[1] - minY) / spanY)).append(' ')
                        .append(fmtNorm((c.v[2] - minX) / spanX)).append(' ')
                        .append(fmtNorm((c.v[3] - minY) / spanY)).append(' ')
                        .append(fmtNorm((c.v[4] - minX) / spanX)).append(' ')
                        .append(fmtNorm((c.v[5] - minY) / spanY));
            }
        }
        return new ParsedSvg(aspect, sb.toString());
    }

    private static void emitMove(List<Cmd> out, double[] m, double x, double y) {
        out.add(new Cmd('M', tx(m, x, y), ty(m, x, y)));
    }

    private static void emitLine(List<Cmd> out, double[] m, double x, double y) {
        out.add(new Cmd('L', tx(m, x, y), ty(m, x, y)));
    }

    private static void emitCubic(List<Cmd> out, double[] m,
                                  double x1, double y1, double x2, double y2, double x, double y) {
        out.add(new Cmd('C', tx(m, x1, y1), ty(m, x1, y1),
                tx(m, x2, y2), ty(m, x2, y2), tx(m, x, y), ty(m, x, y)));
    }

    private static double tx(double[] m, double x, double y) { return m[0] * x + m[2] * y + m[4]; }
    private static double ty(double[] m, double x, double y) { return m[1] * x + m[3] * y + m[5]; }

    private static double[] multiply(double[] a, double[] b) {
        return new double[]{
                a[0] * b[0] + a[2] * b[1],
                a[1] * b[0] + a[3] * b[1],
                a[0] * b[2] + a[2] * b[3],
                a[1] * b[2] + a[3] * b[3],
                a[0] * b[4] + a[2] * b[5] + a[4],
                a[1] * b[4] + a[3] * b[5] + a[5]
        };
    }

    private static double[] parseTransform(String tf) {
        double[] cur = {1, 0, 0, 1, 0, 0};
        Matcher m = TRANSFORM_PATTERN.matcher(tf);
        while (m.find()) {
            String fn = m.group(1).toLowerCase(Locale.ROOT);
            List<Double> args = parseNums(m.group(2));
            double[] next = null;
            if ("matrix".equals(fn) && args.size() >= 6) {
                next = new double[]{args.get(0), args.get(1), args.get(2), args.get(3), args.get(4), args.get(5)};
            } else if ("translate".equals(fn) && !args.isEmpty()) {
                double dx = args.get(0), dy = args.size() > 1 ? args.get(1) : 0;
                next = new double[]{1, 0, 0, 1, dx, dy};
            } else if ("scale".equals(fn) && !args.isEmpty()) {
                double sx = args.get(0), sy = args.size() > 1 ? args.get(1) : sx;
                next = new double[]{sx, 0, 0, sy, 0, 0};
            } else if ("rotate".equals(fn) && !args.isEmpty()) {
                double rad = Math.toRadians(args.get(0));
                double c = Math.cos(rad), s = Math.sin(rad);
                if (args.size() >= 3) {
                    double cx = args.get(1), cy = args.get(2);
                    next = new double[]{c, s, -s, c, cx - c * cx + s * cy, cy - s * cx - c * cy};
                } else {
                    next = new double[]{c, s, -s, c, 0, 0};
                }
            } else if ("skewx".equals(fn) && !args.isEmpty()) {
                next = new double[]{1, 0, Math.tan(Math.toRadians(args.get(0))), 1, 0, 0};
            } else if ("skewy".equals(fn) && !args.isEmpty()) {
                next = new double[]{1, Math.tan(Math.toRadians(args.get(0))), 0, 1, 0, 0};
            }
            if (next != null) cur = multiply(cur, next);
        }
        return cur;
    }

    private static List<Double> parseNums(String s) {
        List<Double> out = new ArrayList<>();
        PathTokenizer tok = new PathTokenizer(s);
        while (tok.hasNumber()) out.add(tok.nextNumber());
        return out;
    }

    private static double attrNum(Element el, String name, double def) {
        String raw = el.getAttribute(name);
        if (raw == null || raw.trim().isEmpty()) return def;
        raw = raw.trim().replaceAll("(px|pt|pc|mm|cm|in|em|ex|%)$", "").trim();
        try { return Double.parseDouble(raw); } catch (NumberFormatException e) { return def; }
    }

    private static String fmt(double v) {
        double r = Math.round(v * 100.0) / 100.0;
        if (Math.abs(r - Math.rint(r)) < 1e-6) return Long.toString(Math.round(r));
        return Double.toString(r);
    }

    private static String fmtNorm(double v) {
        double r = Math.round(v * 10000.0) / 10000.0;
        if (r == 0.0) return "0";
        if (Math.abs(r - Math.rint(r)) < 1e-6) return Long.toString(Math.round(r));
        return Double.toString(r);
    }

    /** Compact SVG path / coordinate tokenizer supporting sign-glued numbers and single-bit arc flags. */
    static final class PathTokenizer {
        private final String s;
        private final int n;
        private int p;

        PathTokenizer(String s) {
            this.s = s != null ? s : "";
            this.n = this.s.length();
        }

        private void skipSep() {
            while (p < n) {
                char c = s.charAt(p);
                if (c <= ' ' || c == ',') p++;
                else break;
            }
        }

        boolean hasMore() {
            skipSep();
            return p < n;
        }

        boolean peekIsCommand() {
            skipSep();
            if (p >= n) return false;
            char c = s.charAt(p);
            return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
        }

        char nextCommand() {
            skipSep();
            if (p >= n) return 0;
            char c = s.charAt(p);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                p++;
                return c;
            }
            return 0;
        }

        boolean hasNumber() {
            skipSep();
            if (p >= n) return false;
            char c = s.charAt(p);
            return (c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.';
        }

        boolean nextFlag() {
            skipSep();
            if (p >= n) return false;
            char c = s.charAt(p);
            if (c == '0' || c == '1') {
                p++;
                return c == '1';
            }
            return nextNumber() != 0.0;
        }

        double nextNumber() {
            skipSep();
            int start = p;
            if (p < n && (s.charAt(p) == '+' || s.charAt(p) == '-')) p++;
            boolean seenDot = false;
            while (p < n) {
                char c = s.charAt(p);
                if (c >= '0' && c <= '9') {
                    p++;
                } else if (c == '.' && !seenDot) {
                    seenDot = true;
                    p++;
                } else {
                    break;
                }
            }
            if (p < n && (s.charAt(p) == 'e' || s.charAt(p) == 'E')) {
                int expStart = p;
                p++;
                if (p < n && (s.charAt(p) == '+' || s.charAt(p) == '-')) p++;
                int digStart = p;
                while (p < n && s.charAt(p) >= '0' && s.charAt(p) <= '9') p++;
                if (p == digStart) p = expStart; // not actually an exponent
            }
            if (p == start) return 0.0;
            try {
                return Double.parseDouble(s.substring(start, p));
            } catch (NumberFormatException e) {
                return 0.0;
            }
        }
    }
}
