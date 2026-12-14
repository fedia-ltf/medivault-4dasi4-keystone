package tn.esprit.medivault.soindomicile.pdf;

import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfGState;
import com.lowagie.text.pdf.PdfShading;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Surface de dessin du PDF exprimée comme le design web : unités « px » CSS, origine en haut à gauche.
 * 1 px = 0,75 pt (page A4 de 210 mm = 794 px, comme la page HTML de l'ordonnance).
 */
public final class Toile {

    public static final float S = 0.75f;
    public static final float LARGEUR = 595f / S;
    public static final float HAUTEUR = 842f / S;

    /** Couleur et opacité. */
    public record Teinte(Color couleur, float opacite) {
        public static Teinte de(String hex) {
            return de(hex, 1f);
        }

        public static Teinte de(String hex, float opacite) {
            return new Teinte(Color.decode(hex), opacite);
        }
    }

    public enum Alignement { GAUCHE, CENTRE, DROITE }

    private final PdfWriter writer;
    private final PdfContentByte cb;

    public Toile(PdfWriter writer) {
        this.writer = writer;
        this.cb = writer.getDirectContent();
    }

    public PdfContentByte contenu() {
        return cb;
    }

    public float x(double px) {
        return (float) (px * S);
    }

    public float y(double py) {
        return (float) ((HAUTEUR - py) * S);
    }

    // ---------------------------------------------------------------- formes

    public void rectangleArrondi(double x, double y, double l, double h, double r, Teinte fond, Teinte bord, double epaisseur) {
        debut(fond, bord, epaisseur);
        if (r > 0) cb.roundRectangle(x(x), y(y + h), (float) (l * S), (float) (h * S), (float) (r * S));
        else cb.rectangle(x(x), y(y + h), (float) (l * S), (float) (h * S));
        fin(fond, bord);
    }

    public void cercle(double cx, double cy, double r, Teinte fond, Teinte bord, double epaisseur, double[] pointilles) {
        debut(fond, bord, epaisseur);
        if (pointilles != null) {
            cb.setLineDash(new float[]{(float) (pointilles[0] * S), (float) (pointilles[1] * S)}, 0f);
            cb.setLineCap(PdfContentByte.LINE_CAP_ROUND);
        }
        cb.circle(x(cx), y(cy), (float) (r * S));
        fin(fond, bord);
    }

    public void ligne(double x1, double y1, double x2, double y2, Teinte couleur, double epaisseur) {
        debut(null, couleur, epaisseur);
        cb.moveTo(x(x1), y(y1));
        cb.lineTo(x(x2), y(y2));
        fin(null, couleur);
    }

    /** Chemin SVG (viewBox de largeur vb) dessiné à l'échelle l / vb depuis le coin (x, y). Remplissage pair-impair (trous). */
    public void svg(String d, double x, double y, double l, double vb, Teinte fond, Teinte trait, double epaisseurVb,
                    double[] pointillesVb) {
        double kx = l / vb, ky = kx;
        debut(fond, trait, epaisseurVb * kx);
        cb.setLineCap(PdfContentByte.LINE_CAP_ROUND);
        cb.setLineJoin(PdfContentByte.LINE_JOIN_ROUND);
        if (pointillesVb != null) {
            cb.setLineDash(new float[]{(float) (pointillesVb[0] * kx * S), (float) (pointillesVb[1] * kx * S)}, 0f);
        }
        for (SvgPath.Segment s : SvgPath.lire(d)) {
            double[] p = s.p();
            switch (s.type()) {
                case 'M' -> cb.moveTo(x(x + p[0] * kx), y(y + p[1] * ky));
                case 'L' -> cb.lineTo(x(x + p[0] * kx), y(y + p[1] * ky));
                case 'C' -> cb.curveTo(x(x + p[0] * kx), y(y + p[1] * ky), x(x + p[2] * kx), y(y + p[3] * ky),
                        x(x + p[4] * kx), y(y + p[5] * ky));
                default -> cb.closePath();
            }
        }
        if (fond != null && trait != null) cb.eoFillStroke();
        else if (fond != null) cb.eoFill();
        else cb.stroke();
        cb.restoreState();
    }

    /** Dégradé horizontal dans un rectangle. */
    public void degradeHorizontal(double x, double y, double l, double h, Color debut, Color finCouleur) {
        PdfShading degrade = PdfShading.simpleAxial(writer, x(x), 0, x(x + l), 0, debut, finCouleur, false, false);
        cb.saveState();
        cb.rectangle(x(x), y(y + h), (float) (l * S), (float) (h * S));
        cb.clip();
        cb.newPath();
        cb.paintShading(degrade);
        cb.restoreState();
    }

    /** Disque rempli d'un dégradé diagonal (haut-gauche → bas-droite). */
    public void disqueDegrade(double cx, double cy, double r, Color debut, Color finCouleur) {
        PdfShading degrade = PdfShading.simpleAxial(writer, x(cx - r), y(cy - r), x(cx + r), y(cy + r), debut, finCouleur, true, true);
        cb.saveState();
        cb.circle(x(cx), y(cy), (float) (r * S));
        cb.clip();
        cb.newPath();
        cb.paintShading(degrade);
        cb.restoreState();
    }

    /** Limite le dessin à un rectangle arrondi jusqu'au prochain {@link #finDecoupe()}. */
    public void decoupeArrondie(double x, double y, double l, double h, double r) {
        cb.saveState();
        cb.roundRectangle(x(x), y(y + h), (float) (l * S), (float) (h * S), (float) (r * S));
        cb.clip();
        cb.newPath();
    }

    public void decoupe(double x, double y, double l, double h) {
        cb.saveState();
        cb.rectangle(x(x), y(y + h), (float) (l * S), (float) (h * S));
        cb.clip();
        cb.newPath();
    }

    public void finDecoupe() {
        cb.restoreState();
    }

    /** Rotation (degrés, sens inverse des aiguilles d'une montre) autour d'un point, jusqu'au prochain {@link #finRotation()}. */
    public void rotation(double degres, double cx, double cy) {
        double a = Math.toRadians(degres), cos = Math.cos(a), sin = Math.sin(a);
        float px = x(cx), py = y(cy);
        cb.saveState();
        cb.concatCTM((float) cos, (float) sin, (float) -sin, (float) cos,
                (float) (px - px * cos + py * sin), (float) (py - px * sin - py * cos));
    }

    public void finRotation() {
        cb.restoreState();
    }

    // ---------------------------------------------------------------- texte

    public double largeur(String texte, BaseFont police, double taille, double espacement) {
        texte = affichable(texte, police);
        return police.getWidthPoint(texte, (float) (taille * S)) / S + espacement * Math.max(0, texte.length() - 1);
    }

    /** Retire les caractères que la police ne sait pas dessiner (ex. arabe avec une police latine). */
    public static String affichable(String texte, BaseFont police) {
        if (texte == null) return "";
        StringBuilder sb = new StringBuilder(texte.length());
        texte.codePoints().forEach(c -> {
            if (c == ' ' || police.charExists(c)) sb.appendCodePoint(c);
        });
        return sb.toString();
    }

    /** Écrit un texte, y = ligne de base. Retourne sa largeur (px). */
    public double texte(double x, double y, String texte, BaseFont police, double taille, Teinte couleur, Alignement alignement,
                        double espacement) {
        texte = affichable(texte, police);
        double l = largeur(texte, police, taille, espacement);
        double depart = switch (alignement) {
            case GAUCHE -> x;
            case CENTRE -> x - l / 2;
            case DROITE -> x - l;
        };
        cb.saveState();
        opacite(couleur, null);
        cb.beginText();
        cb.setFontAndSize(police, (float) (taille * S));
        cb.setCharacterSpacing((float) (espacement * S));
        cb.setColorFill(couleur.couleur());
        cb.setTextMatrix(x(depart), y(y));
        cb.showText(texte);
        cb.endText();
        cb.restoreState();
        return l;
    }

    /** Un caractère centré en (x, y) et tourné de « degres » (sens inverse des aiguilles d'une montre). */
    public void caractereTourne(double x, double y, String c, BaseFont police, double taille, Teinte couleur, double degres) {
        cb.saveState();
        opacite(couleur, null);
        cb.beginText();
        cb.setFontAndSize(police, (float) (taille * S));
        cb.setColorFill(couleur.couleur());
        cb.showTextAligned(PdfContentByte.ALIGN_CENTER, c, x(x), y(y), (float) degres);
        cb.endText();
        cb.restoreState();
    }

    public double texte(double x, double y, String texte, BaseFont police, double taille, Teinte couleur) {
        return texte(x, y, texte, police, taille, couleur, Alignement.GAUCHE, 0);
    }

    /** Texte réduit avec « … » pour tenir dans une largeur. */
    public String tronquer(String texte, BaseFont police, double taille, double largeurMax) {
        if (largeur(texte, police, taille, 0) <= largeurMax) return texte;
        String t = texte;
        while (t.length() > 1 && largeur(t + "…", police, taille, 0) > largeurMax) {
            t = t.substring(0, t.length() - 1);
        }
        return t.stripTrailing() + "…";
    }

    /** Découpe un texte en lignes (au plus maxLignes) qui tiennent dans largeurMax. */
    public List<String> lignes(String texte, BaseFont police, double taille, double largeurMax, int maxLignes) {
        List<String> lignes = new ArrayList<>();
        StringBuilder courante = new StringBuilder();
        for (String mot : texte.trim().split("\\s+")) {
            String essai = courante.isEmpty() ? mot : courante + " " + mot;
            if (largeur(essai, police, taille, 0) <= largeurMax || courante.isEmpty()) {
                courante.setLength(0);
                courante.append(essai);
            } else {
                lignes.add(courante.toString());
                courante.setLength(0);
                courante.append(mot);
            }
        }
        if (!courante.isEmpty()) lignes.add(courante.toString());
        if (lignes.size() > maxLignes) {
            List<String> coupees = new ArrayList<>(lignes.subList(0, maxLignes));
            String derniere = coupees.get(maxLignes - 1) + " " + lignes.get(maxLignes);
            coupees.set(maxLignes - 1, tronquer(derniere + "…", police, taille, largeurMax));
            return coupees;
        }
        for (int i = 0; i < lignes.size(); i++) {
            lignes.set(i, tronquer(lignes.get(i), police, taille, largeurMax));
        }
        return lignes;
    }

    // ---------------------------------------------------------------- outils

    private void debut(Teinte fond, Teinte bord, double epaisseur) {
        cb.saveState();
        opacite(fond, bord);
        if (fond != null) cb.setColorFill(fond.couleur());
        if (bord != null) {
            cb.setColorStroke(bord.couleur());
            cb.setLineWidth((float) (epaisseur * S));
        }
    }

    private void fin(Teinte fond, Teinte bord) {
        if (fond != null && bord != null) cb.fillStroke();
        else if (fond != null) cb.fill();
        else if (bord != null) cb.stroke();
        else cb.newPath();
        cb.restoreState();
    }

    private void opacite(Teinte fond, Teinte bord) {
        float f = fond == null ? 1f : fond.opacite();
        float b = bord == null ? 1f : bord.opacite();
        if (f < 1f || b < 1f) {
            PdfGState etat = new PdfGState();
            etat.setFillOpacity(f);
            etat.setStrokeOpacity(b);
            cb.setGState(etat);
        }
    }
}
