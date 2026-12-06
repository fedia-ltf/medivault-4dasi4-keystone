package tn.esprit.medivault.ordonnance.services.pdf;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lecture d'un chemin SVG (attribut « d ») en segments absolus M, L, C, Z.
 * Les arcs (A) sont convertis en courbes de Bézier : on réutilise ainsi les icônes du design web de l'ordonnance.
 */
public final class SvgPath {

    /** Un segment : type M, L, C ou Z et ses coordonnées absolues (0, 2 ou 6 nombres). */
    public record Segment(char type, double[] p) {
    }

    private static final Pattern JETON = Pattern.compile("[MmLlHhVvCcSsZzAa]|-?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE]-?\\d+)?");

    private SvgPath() {
    }

    public static List<Segment> lire(String d) {
        List<String> jetons = new ArrayList<>();
        Matcher m = JETON.matcher(d);
        while (m.find()) {
            jetons.add(m.group());
        }
        List<Segment> out = new ArrayList<>();
        int[] i = {0};
        char cmd = 'M';
        double x = 0, y = 0, sx = 0, sy = 0;
        double[] dernierCtrl = null;
        while (i[0] < jetons.size()) {
            String t = jetons.get(i[0]);
            if (Character.isLetter(t.charAt(0))) {
                cmd = t.charAt(0);
                i[0]++;
            }
            if (cmd == 'Z' || cmd == 'z') {
                out.add(new Segment('Z', new double[0]));
                x = sx;
                y = sy;
                dernierCtrl = null;
                continue;
            }
            boolean rel = Character.isLowerCase(cmd);
            switch (Character.toUpperCase(cmd)) {
                case 'M' -> {
                    double nx = n(jetons, i), ny = n(jetons, i);
                    if (rel) { nx += x; ny += y; }
                    x = sx = nx;
                    y = sy = ny;
                    out.add(new Segment('M', new double[]{x, y}));
                    cmd = rel ? 'l' : 'L';
                    dernierCtrl = null;
                }
                case 'L' -> {
                    double nx = n(jetons, i), ny = n(jetons, i);
                    if (rel) { nx += x; ny += y; }
                    x = nx;
                    y = ny;
                    out.add(new Segment('L', new double[]{x, y}));
                    dernierCtrl = null;
                }
                case 'H' -> {
                    double nx = n(jetons, i);
                    x = rel ? x + nx : nx;
                    out.add(new Segment('L', new double[]{x, y}));
                    dernierCtrl = null;
                }
                case 'V' -> {
                    double ny = n(jetons, i);
                    y = rel ? y + ny : ny;
                    out.add(new Segment('L', new double[]{x, y}));
                    dernierCtrl = null;
                }
                case 'C' -> {
                    double[] v = new double[6];
                    for (int k = 0; k < 6; k++) v[k] = n(jetons, i) + (rel ? (k % 2 == 0 ? x : y) : 0);
                    out.add(new Segment('C', v));
                    dernierCtrl = new double[]{v[2], v[3]};
                    x = v[4];
                    y = v[5];
                }
                case 'S' -> {
                    double[] v = new double[4];
                    for (int k = 0; k < 4; k++) v[k] = n(jetons, i) + (rel ? (k % 2 == 0 ? x : y) : 0);
                    double c1x = dernierCtrl == null ? x : 2 * x - dernierCtrl[0];
                    double c1y = dernierCtrl == null ? y : 2 * y - dernierCtrl[1];
                    out.add(new Segment('C', new double[]{c1x, c1y, v[0], v[1], v[2], v[3]}));
                    dernierCtrl = new double[]{v[0], v[1]};
                    x = v[2];
                    y = v[3];
                }
                case 'A' -> {
                    double rx = n(jetons, i), ry = n(jetons, i), phi = n(jetons, i);
                    int fa = (int) n(jetons, i), fs = (int) n(jetons, i);
                    double nx = n(jetons, i), ny = n(jetons, i);
                    if (rel) { nx += x; ny += y; }
                    out.addAll(arc(x, y, rx, ry, phi, fa, fs, nx, ny));
                    x = nx;
                    y = ny;
                    dernierCtrl = null;
                }
                default -> throw new IllegalArgumentException("Commande SVG non prise en charge : " + cmd);
            }
        }
        return out;
    }

    private static double n(List<String> jetons, int[] i) {
        return Double.parseDouble(jetons.get(i[0]++));
    }

    /** Arc elliptique SVG → courbes de Bézier (algorithme de la spécification SVG, annexe F.6). */
    private static List<Segment> arc(double x1, double y1, double rx, double ry, double phiDeg,
                                     int grandArc, int sens, double x2, double y2) {
        List<Segment> out = new ArrayList<>();
        if (rx == 0 || ry == 0) {
            out.add(new Segment('L', new double[]{x2, y2}));
            return out;
        }
        double phi = Math.toRadians(phiDeg), cp = Math.cos(phi), sp = Math.sin(phi);
        double dx = (x1 - x2) / 2, dy = (y1 - y2) / 2;
        double x1p = cp * dx + sp * dy, y1p = -sp * dx + cp * dy;
        rx = Math.abs(rx);
        ry = Math.abs(ry);
        double lambda = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry);
        if (lambda > 1) {
            rx *= Math.sqrt(lambda);
            ry *= Math.sqrt(lambda);
        }
        double num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p;
        double den = rx * rx * y1p * y1p + ry * ry * x1p * x1p;
        double co = Math.sqrt(Math.max(0, num / den)) * (grandArc == sens ? -1 : 1);
        double cxp = co * rx * y1p / ry, cyp = -co * ry * x1p / rx;
        double cx = cp * cxp - sp * cyp + (x1 + x2) / 2, cy = sp * cxp + cp * cyp + (y1 + y2) / 2;
        double t1 = angle(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry);
        double dt = angle((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry);
        if (sens == 0 && dt > 0) dt -= 2 * Math.PI;
        else if (sens == 1 && dt < 0) dt += 2 * Math.PI;
        int parts = Math.max(1, (int) Math.ceil(Math.abs(dt) / (Math.PI / 2)));
        double d = dt / parts, k = 4.0 / 3 * Math.tan(d / 4);
        for (int s = 0; s < parts; s++) {
            double a1 = t1 + s * d, a2 = t1 + (s + 1) * d;
            double[] u = {
                    Math.cos(a1) - k * Math.sin(a1), Math.sin(a1) + k * Math.cos(a1),
                    Math.cos(a2) + k * Math.sin(a2), Math.sin(a2) - k * Math.cos(a2),
                    Math.cos(a2), Math.sin(a2)};
            double[] p = new double[6];
            for (int j = 0; j < 6; j += 2) {
                p[j] = cp * rx * u[j] - sp * ry * u[j + 1] + cx;
                p[j + 1] = sp * rx * u[j] + cp * ry * u[j + 1] + cy;
            }
            out.add(new Segment('C', p));
        }
        return out;
    }

    private static double angle(double ux, double uy, double vx, double vy) {
        return Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy);
    }
}
