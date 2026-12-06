package tn.esprit.medivault.soindomicile.pdf;

import com.lowagie.text.Document;
import com.lowagie.text.PageSize;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfAction;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;
import tn.esprit.medivault.soindomicile.pdf.Toile.Alignement;
import tn.esprit.medivault.soindomicile.pdf.Toile.Teinte;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fiche de soin à domicile (PDF A4) envoyée à l'infirmier sur WhatsApp et téléchargeable par le pharmacien.
 * Même charte que l'ordonnance MediVault : en-tête dégradé, carte patient, « Soin/ », consignes, signature et tampon.
 * Dimensions en px CSS (cf. {@link Toile}).
 */
@Component
public class FicheSoinPdf {

    private static final Teinte BLANC = Teinte.de("#ffffff");
    private static final Teinte NAVY_900 = Teinte.de("#0a1f44");
    private static final Teinte NAVY_700 = Teinte.de("#16356f");
    private static final Teinte BLEU_600 = Teinte.de("#2563eb");
    private static final Teinte BLEU_500 = Teinte.de("#3b82f6");
    private static final Teinte BLEU_100 = Teinte.de("#dbeafe");
    private static final Teinte BLEU_50 = Teinte.de("#eff6ff");
    private static final Teinte ARDOISE_500 = Teinte.de("#64748b");
    private static final Teinte ARDOISE_400 = Teinte.de("#94a3b8");
    private static final Teinte ARDOISE_200 = Teinte.de("#e2e8f0");
    private static final Teinte ARDOISE_100 = Teinte.de("#f1f5f9");
    private static final Teinte VERT_600 = Teinte.de("#059669");
    private static final Teinte VERT_50 = Teinte.de("#ecfdf5");
    private static final Teinte AMBRE_700 = Teinte.de("#b45309");
    private static final Teinte AMBRE_50 = Teinte.de("#fffbeb");
    private static final Teinte AMBRE_200 = Teinte.de("#fde68a");
    private static final Teinte VAULT = Teinte.de("#bcd4ff");
    private static final Teinte TAMPON = Teinte.de("#2563eb", .9f);

    private static final DateTimeFormatter FORMAT_JOUR_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm");

    private static final double PW = Toile.LARGEUR;
    private static final double MARGE = 40;
    private static final double DROITE = PW - MARGE;
    private static final double HAUT_ENTETE = 150;
    private static final double HAUT_PIED = 58;
    private static final double Y_PIED = Toile.HAUTEUR - HAUT_PIED;
    private static final double BAS_SIGNATURE = Y_PIED - 22;

    // Icônes (chemins SVG, viewBox 24 sauf mention contraire)
    private static final String LOGO_CROIX = "M16.5 10h7v6.5H30v7h-6.5V30h-7v-6.5H10v-7h6.5z"; // viewBox 40
    private static final String BOUCLIER = "M12 2l7 4v6c0 5-3.5 8.5-7 10-3.5-1.5-7-5-7-10V6z M9 12l2 2 4-4";
    private static final String CALENDRIER = "M6 5h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z M3 10h18 M8 3v4 M16 3v4";
    private static final String SERINGUE = "M18 2l4 4 M17 7l3-3 M19 9L8.7 19.3a2.4 2.4 0 0 1-3.4 0l-.6-.6a2.4 2.4 0 0 1 0-3.4L15 5 M9 11l4 4 M5 19l-3 3 M14 4l6 6";
    private static final String GOUTTE = "M12 2.7C9 7 6 10.3 6 14a6 6 0 0 0 12 0c0-3.7-3-7-6-11.3z";
    private static final String POULS = "M22 12h-4l-3 9L9 3l-3 9H2";
    private static final String AMPOULE = "M9 18h6 M10 22h4 M12 2a7 7 0 0 0-4 12.7V17h8v-2.3A7 7 0 0 0 12 2z";
    private static final String PERSONNE = "M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2 M12 3a4 4 0 1 0 0 8a4 4 0 0 0 0-8z";
    private static final String CROIX_PHARMACIE = "M10 3h4v7h7v4h-7v7h-4v-7H3v-4h7z";
    private static final String REPERE_TRAIT = "M12 22s7-7.75 7-13a7 7 0 0 0-14 0c0 5.25 7 13 7 13z M12 6.5a2.5 2.5 0 1 0 0 5a2.5 2.5 0 0 0 0-5z";
    private static final String STETHOSCOPE = "M5 3v6a5 5 0 0 0 10 0V3 M10 14v2a5 5 0 0 0 10 0v-2 M20 14a2 2 0 1 0 0-4a2 2 0 0 0 0 4z";
    private static final String PRESSE_PAPIERS = "M9 3h6v4H9z M7 5H5v16h14V5h-2 M8 12h8 M8 16h5";
    private static final String ALERTE = "M12 3l10 18H2z M12 10v4 M12 17.5v.5";
    private static final String TELEPHONE = "M6.6 10.8a15.1 15.1 0 0 0 6.6 6.6l2.2-2.2a1 1 0 0 1 1-.25 11.4 11.4 0 0 0 3.6.57 1 1 0 0 1 1 1V20"
            + "a1 1 0 0 1-1 1A17 17 0 0 1 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.25.2 2.45.57 3.57a1 1 0 0 1-.25 1z";
    private static final String REPERE = "M12 2a7 7 0 0 0-7 7c0 5.25 7 13 7 13s7-7.75 7-13a7 7 0 0 0-7-7zm0 9.5A2.5 2.5 0 1 1 12 6.5a2.5 2.5 0 0 1 0 5z";
    private static final String ENVELOPPE = "M3 5h18a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zm9 7.2L20 7H4z";
    private static final String FILIGRANE_CROIX = "M84 48h32v36h36v32h-36v36H84v-36H48V84h36z"; // viewBox 200
    private static final String TAMPON_CROIX = "M72 46h16v11h11v16H88v11H72V73H61V57h11z"; // viewBox 160
    private static final String ETOILE = "M5 0l1.2 3.6H10L7 5.8l1.2 3.6L5 7.2 1.8 9.4 3 5.8 0 3.6h3.8z"; // viewBox 10

    private final BaseFont regular = police("PlusJakartaSans-Regular.ttf");
    private final BaseFont medium = police("PlusJakartaSans-Medium.ttf");
    private final BaseFont semiBold = police("PlusJakartaSans-SemiBold.ttf");
    private final BaseFont bold = police("PlusJakartaSans-Bold.ttf");
    private final BaseFont extraBold = police("PlusJakartaSans-ExtraBold.ttf");
    private final BaseFont playfairSemiBold = police("PlayfairDisplay-SemiBoldItalic.ttf");
    private final BaseFont playfairBold = police("PlayfairDisplay-BoldItalic.ttf");

    public byte[] generer(FicheSoin f) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 0, 0, 0, 0);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, sortie);
            document.addTitle("Fiche de soin " + f.reference());
            document.addAuthor(valeur(f.pharmacieNom()));
            document.addCreator("MediVault");
            document.open();
            Toile t = new Toile(writer);

            entete(t, f);
            filigrane(t);
            double y = titre(t, f);
            y = cartePatient(t, f, y);
            y = carteAdresse(t, f, y);
            y = soin(t, f, y);
            y = intervenants(t, f, y);
            if (f.medecinNom() != null || f.seuilAlerte() != null) {
                y = suivi(t, f, y);
            }
            consignes(t, y + 4);
            basDePage(t, f);
            piedDePage(t, f);
        } catch (Exception e) {
            throw new IllegalStateException("Fiche de soin " + f.reference() + " impossible à générer", e);
        } finally {
            document.close();
        }
        return sortie.toByteArray();
    }

    // ---------------------------------------------------------------- blocs

    private void entete(Toile t, FicheSoin f) {
        double h = HAUT_ENTETE;
        t.degradeHorizontal(0, 0, PW * 0.55 + 2, h, NAVY_900.couleur(), NAVY_700.couleur());
        t.degradeHorizontal(PW * 0.55, 0, PW * 0.45 + 1, h, NAVY_700.couleur(), BLEU_600.couleur());
        t.decoupe(0, 0, PW, h);
        Teinte cercle = Teinte.de("#ffffff", .12f);
        t.cercle(PW - 60, 0, 170, null, cercle, 1.5, null);
        t.cercle(PW - 70, 20, 110, null, cercle, 1.5, null);
        t.finDecoupe();
        t.svg("M0 34 C200 0 600 0 800 34 Z", 0, h - 34, PW, 800, BLANC, null, 0, null);

        t.rectangleArrondi(MARGE, 30, 58, 58, 16, Teinte.de("#ffffff", .12f), Teinte.de("#ffffff", .25f), 1);
        double k = 38 / 40.0;
        t.cercle(MARGE + 29, 59, 16 * k, null, Teinte.de("#ffffff", .55f), 1.6 * k, new double[]{1 * k, 4 * k});
        t.svg(LOGO_CROIX, MARGE + 10, 40, 38, 40, BLANC, null, 0, null);
        double l = t.texte(112, 64, "Medi", extraBold, 30, BLANC);
        t.texte(112 + l, 64, "Vault", playfairSemiBold, 30, VAULT);
        t.texte(112, 84, "SOIN À DOMICILE", medium, 11, Teinte.de("#ffffff", .65f), Alignement.GAUCHE, 2.5);

        t.texte(DROITE, 52, t.tronquer(valeur(f.pharmacieNom()), bold, 19, 300), bold, 19, BLANC, Alignement.DROITE, 0);
        t.texte(DROITE, 71, "Pharmacie prestataire", medium, 13.5, Teinte.de("#ffffff", .8f), Alignement.DROITE, 0);
        String badge = "Visite n° " + (f.visiteId() == null ? "—" : f.visiteId());
        double lb = t.largeur(badge, semiBold, 12, 0) + 24 + 19;
        t.rectangleArrondi(DROITE - lb, 81, lb, 24, 12, Teinte.de("#ffffff", .14f), Teinte.de("#ffffff", .22f), 1);
        t.svg(BOUCLIER, DROITE - lb + 12, 87, 13, 24, null, BLANC, 2.4, null);
        t.texte(DROITE - 12, 97.5, badge, semiBold, 12, BLANC, Alignement.DROITE, 0);
    }

    private void filigrane(Toile t) {
        Teinte f = Teinte.de("#2563eb", .045f);
        double x = PW - 270, y = 430, taille = 340, k = taille / 200;
        t.cercle(x + 100 * k, y + 100 * k, 92 * k, null, f, 8 * k, null);
        t.cercle(x + 100 * k, y + 100 * k, 72 * k, null, f, 7 * k, new double[]{3 * k, 14 * k});
        t.svg(FILIGRANE_CROIX, x, y, taille, 200, f, null, 0, null);
    }

    private double titre(Toile t, FicheSoin f) {
        double y = HAUT_ENTETE + 22;
        double l = t.texte(MARGE, y + 32, "Fiche de soin", extraBold, 32, NAVY_900, Alignement.GAUCHE, -0.8);
        double l2 = t.texte(MARGE + l + 14, y + 32, "Réf. ", medium, 12.5, ARDOISE_500);
        t.texte(MARGE + l + 14 + l2, y + 32, f.reference(), bold, 12.5, NAVY_700);
        String quand = f.date() != null ? "Le " + f.date().format(FORMAT_JOUR_HEURE) : "Date à confirmer";
        double ld = t.largeur(quand, semiBold, 13.5, 0) + 56;
        t.rectangleArrondi(DROITE - ld, y + 4, ld, 38, 12, BLEU_50, BLEU_100, 1);
        t.svg(CALENDRIER, DROITE - ld + 14, y + 14, 18, 24, null, BLEU_600, 2, null);
        t.texte(DROITE - 14, y + 28, quand, semiBold, 13.5, NAVY_700, Alignement.DROITE, 0);
        return y + 62;
    }

    private double cartePatient(Toile t, FicheSoin f, double y) {
        String nom = valeur(f.patientNom());
        t.rectangleArrondi(MARGE, y, PW - 2 * MARGE, 80, 14, BLANC, ARDOISE_200, 1);
        t.disqueDegrade(85, y + 40, 23, BLEU_500.couleur(), NAVY_700.couleur());
        t.texte(85, y + 46, initiales(nom), bold, 16, BLANC, Alignement.CENTRE, 0);
        String[][] colonnes = {{"PATIENT", nom}, {"TÉLÉPHONE", valeur(f.patientTelephone())}, {"E-MAIL", valeur(f.patientEmail())}};
        double[] poids = {1.0, 0.8, 1.25};
        double total = PW - 2 * MARGE - 90 - 22, somme = 3.05, x = 130;
        for (int i = 0; i < 3; i++) {
            double largeur = total * poids[i] / somme;
            double tx = x + (i > 0 ? 11 : 0);
            double taille = i == 0 ? 15.5 : 13;
            if (i > 0) t.ligne(x - 11, y + 20, x - 11, y + 60, ARDOISE_200, 1);
            t.texte(tx, y + 33, colonnes[i][0], bold, 10.5, ARDOISE_400, Alignement.GAUCHE, 1.4);
            t.texte(tx, y + 55, t.tronquer(colonnes[i][1], semiBold, taille, largeur - 18), semiBold, taille, NAVY_900);
            x += largeur;
        }
        return y + 80 + 12;
    }

    private double carteAdresse(Toile t, FicheSoin f, double y) {
        double h = 62;
        t.rectangleArrondi(MARGE, y, PW - 2 * MARGE, h, 14, BLANC, ARDOISE_200, 1);
        t.rectangleArrondi(MARGE + 20, y + 13, 36, 36, 10, BLEU_50, null, 0);
        t.svg(REPERE_TRAIT, MARGE + 28, y + 21, 20, 24, null, BLEU_600, 2, null);
        double tx = MARGE + 72;
        t.texte(tx, y + 25, "ADRESSE DU SOIN", bold, 10.5, ARDOISE_400, Alignement.GAUCHE, 1.4);
        String lien = f.lienCarte();
        double largeurLien = 0;
        if (lien != null) {
            String libelle = "Ouvrir la position GPS";
            largeurLien = t.largeur(libelle, semiBold, 12, 0) + 26;
            double bx = DROITE - 18 - largeurLien, by = y + 18;
            t.rectangleArrondi(bx, by, largeurLien, 26, 13, BLEU_50, BLEU_100, 1);
            t.texte(bx + 13, by + 17.5, libelle, semiBold, 12, BLEU_600);
            t.contenu().setAction(new PdfAction(lien), t.x(bx), t.y(by + 26), t.x(bx + largeurLien), t.y(by));
        }
        String adresse = t.tronquer(valeur(adresseLatine(f.adresse(), semiBold)), semiBold, 15, DROITE - 18 - largeurLien - 16 - tx);
        t.texte(tx, y + 46, adresse, semiBold, 15, NAVY_900);
        return y + h + 22;
    }

    private double soin(Toile t, FicheSoin f, double y) {
        double l = t.texte(MARGE, y + 30, "Soin/", playfairBold, 34, BLEU_600);
        String statut = libelleStatut(f.statut());
        double lc = t.texte(DROITE, y + 24, "Soin à domicile", semiBold, 12, ARDOISE_500, Alignement.DROITE, 0);
        t.degradeHorizontal(MARGE + l + 14, y + 19, DROITE - lc - 14 - (MARGE + l + 14), 1, ARDOISE_200.couleur(), BLANC.couleur());
        y += 46;

        double h = 104, largeurCarte = PW - 2 * MARGE;
        t.rectangleArrondi(MARGE, y, largeurCarte, h, 14, BLANC, ARDOISE_200, 1);
        t.decoupeArrondie(MARGE, y, largeurCarte, h, 14);
        t.rectangleArrondi(MARGE, y, 4, h, 0, BLEU_500, null, 0);
        t.finDecoupe();
        t.rectangleArrondi(MARGE + 24, y + 16, 44, 44, 12, BLEU_50, null, 0);
        t.svg(iconeSoin(f.typeSoin()), MARGE + 35, y + 27, 22, 24, null, BLEU_600, 2, null);

        double tx = MARGE + 24 + 44 + 16;
        String type = valeur(f.typeSoin());
        double ln = t.texte(tx, y + 33, t.tronquer(type, bold, 17, 300), bold, 17, NAVY_900);
        String etiquette = f.reference();
        double le = t.largeur(etiquette, bold, 12, 0) + 18;
        t.rectangleArrondi(tx + ln + 10, y + 19, le, 20, 6, ARDOISE_100, null, 0);
        t.texte(tx + ln + 19, y + 33, etiquette, bold, 12, NAVY_700);

        List<String> details = new ArrayList<>();
        if (f.medicament() != null) details.add(f.medicament());
        if (f.dose() != null) details.add("dose : " + f.dose());
        if (f.posologie() != null) details.add(f.posologie());
        String detail = details.isEmpty() ? "Soin sans médicament à administrer." : String.join(" · ", details);
        t.texte(tx, y + 55, t.tronquer(detail, regular, 14, DROITE - 24 - tx), regular, 14, ARDOISE_500);

        List<String[]> pastilles = new ArrayList<>();
        pastilles.add(new String[]{f.ordonnanceCode() != null ? "Ordonnance " + f.ordonnanceCode() : "Sans ordonnance", "bleu"});
        if (f.medicamentSensible()) pastilles.add(new String[]{"Médicament sensible", "ambre"});
        pastilles.add(new String[]{statut, "vert"});
        double x = tx;
        for (String[] p : pastilles) {
            Teinte fond = switch (p[1]) { case "ambre" -> AMBRE_50; case "vert" -> VERT_50; default -> BLEU_50; };
            Teinte texte = switch (p[1]) { case "ambre" -> AMBRE_700; case "vert" -> VERT_600; default -> BLEU_600; };
            double lp = t.largeur(p[0], semiBold, 12, 0) + 20;
            t.rectangleArrondi(x, y + 68, lp, 22, 11, fond, null, 0);
            t.texte(x + 10, y + 83, p[0], semiBold, 12, texte);
            x += lp + 8;
        }
        return y + h + 14;
    }

    /** Infirmier affecté et pharmacie, côte à côte. */
    private double intervenants(Toile t, FicheSoin f, double y) {
        double h = 96, ecart = 14, l = (PW - 2 * MARGE - ecart) / 2;
        bloc(t, MARGE, y, l, h, PERSONNE, "INFIRMIER(ÈRE)", valeur(f.infirmierNom()),
                List.of(f.infirmierTelephone() != null ? "Tél. " + f.infirmierTelephone() : "Téléphone non renseigné"));
        List<String> pharmacie = new ArrayList<>();
        pharmacie.add(f.pharmacieAdresse() != null ? f.pharmacieAdresse() : "Adresse non renseignée");
        if (f.pharmacieTelephone() != null) pharmacie.add("Tél. " + f.pharmacieTelephone());
        bloc(t, MARGE + l + ecart, y, l, h, CROIX_PHARMACIE, "PHARMACIE", valeur(f.pharmacieNom()), pharmacie);
        return y + h + 14;
    }

    private void bloc(Toile t, double x, double y, double l, double h, String icone, String libelle, String titre, List<String> details) {
        t.rectangleArrondi(x, y, l, h, 14, BLANC, ARDOISE_200, 1);
        t.rectangleArrondi(x + 18, y + 18, 40, 40, 11, BLEU_50, null, 0);
        t.svg(icone, x + 28, y + 28, 20, 24, null, BLEU_600, 2, null);
        double tx = x + 72, largeur = l - 72 - 16;
        t.texte(tx, y + 30, libelle, bold, 10.5, ARDOISE_400, Alignement.GAUCHE, 1.4);
        t.texte(tx, y + 52, t.tronquer(titre, bold, 15.5, largeur), bold, 15.5, NAVY_900);
        for (int i = 0; i < Math.min(2, details.size()); i++) {
            t.texte(tx, y + 71 + 16 * i, t.tronquer(details.get(i), regular, 12.5, largeur), regular, 12.5, ARDOISE_500);
        }
    }

    /** Suivi prescrit par le médecin : rythme et seuils d'alerte à surveiller. */
    private double suivi(Toile t, FicheSoin f, double y) {
        double h = 58;
        t.rectangleArrondi(MARGE, y, PW - 2 * MARGE, h, 14, AMBRE_50, AMBRE_200, 1);
        t.svg(STETHOSCOPE, MARGE + 20, y + 19, 20, 24, null, AMBRE_700, 2, null);
        String prescripteur = "Suivi prescrit par " + (f.medecinNom() != null ? docteur(f.medecinNom()) : "le médecin")
                + (f.frequence() != null ? " · " + f.frequence() : "");
        double tx = MARGE + 54, largeur = DROITE - 20 - tx;
        t.texte(tx, y + 25, t.tronquer(prescripteur, bold, 13.5, largeur), bold, 13.5, AMBRE_700);
        String seuils = f.seuilAlerte() != null ? "Prévenir le médecin si : " + seuils(f.seuilAlerte())
                : "Aucun seuil d'alerte : relever les mesures habituelles.";
        t.texte(tx, y + 44, t.tronquer(seuils, medium, 12.5, largeur), medium, 12.5, NAVY_900);
        return y + h + 14;
    }

    private void consignes(Toile t, double y) {
        double h = 122;
        t.rectangleArrondi(MARGE, y, PW - 2 * MARGE, h, 14, BLEU_50, BLEU_100, 1);
        t.svg(AMPOULE, MARGE + 22, y + 16, 18, 24, null, BLEU_600, 2.2, null);
        t.texte(MARGE + 48, y + 30, "CONSIGNES", bold, 14, NAVY_700, Alignement.GAUCHE, 1.2);
        String[] icones = {BOUCLIER, PRESSE_PAPIERS, ALERTE};
        String[] textes = {"Vérifier l'identité du patient et son ordonnance.",
                "Relever les mesures et saisir le rapport dans MediVault.",
                "Prévenir le médecin si une mesure est anormale."};
        double largeur = (PW - 2 * MARGE - 44 - 24) / 3;
        for (int i = 0; i < 3; i++) {
            double bx = MARGE + 22 + i * (largeur + 12);
            t.rectangleArrondi(bx, y + 44, largeur, 64, 10, BLANC, BLEU_100, 1);
            t.rectangleArrondi(bx + 12, y + 54, 28, 28, 8, BLEU_600, null, 0);
            t.svg(icones[i], bx + 18.5, y + 60.5, 15, 24, null, BLANC, 2.2, null);
            List<String> lignes = t.lignes(textes[i], medium, 13.5, largeur - 50 - 10, 3);
            for (int j = 0; j < lignes.size(); j++) {
                t.texte(bx + 50, y + 65 + j * 17, lignes.get(j), medium, 13.5, NAVY_900);
            }
        }
    }

    /** Relevé à compléter, signature de l'infirmier et tampon. */
    private void basDePage(Toile t, FicheSoin f) {
        double sy = BAS_SIGNATURE;
        double bx = MARGE, bw = 250, bh = 96, by = sy - bh;
        t.rectangleArrondi(bx, by, bw, bh, 12, BLANC, ARDOISE_200, 1);
        t.texte(bx + 16, by + 24, "À COMPLÉTER SUR PLACE", bold, 10.5, ARDOISE_400, Alignement.GAUCHE, 1.4);
        String[] champs = {"Tension", "Glycémie (g/L)", "Heure du soin"};
        for (int i = 0; i < champs.length; i++) {
            double ly = by + 46 + i * 19;
            t.texte(bx + 16, ly, champs[i], medium, 12, ARDOISE_500);
            t.ligne(bx + 120, ly + 2, bx + bw - 16, ly + 2, ARDOISE_200, 1);
        }

        double taille = 118, k = taille / 160, sx = DROITE - taille, sty = sy - 14 - taille;
        t.rotation(8, sx + taille / 2, sty + taille / 2);
        t.cercle(sx + 80 * k, sty + 80 * k, 74 * k, null, TAMPON, 4 * k, null);
        t.cercle(sx + 80 * k, sty + 80 * k, 66 * k, null, TAMPON, 1.2 * k, null);
        t.cercle(sx + 80 * k, sty + 64 * k, 32 * k, null, TAMPON, 2.4 * k, new double[]{1.5 * k, 6 * k});
        t.svg(TAMPON_CROIX, sx, sty, taille, 160, TAMPON, null, 0, null);
        texteEnArc(t, "MediVault", 22 * k, 52 * k, sx + 80 * k, sty + 86 * k);
        for (double ex : new double[]{26, 124}) {
            t.svg(ETOILE, sx + ex * k, sty + 77 * k, 10 * k, 10, TAMPON, null, 0, null);
        }
        t.finRotation();

        double x = sx - 16 - 190;
        t.ligne(x, sy - 46, x + 190, sy - 46, ARDOISE_200, 1);
        t.texte(x + 95, sy - 27, t.tronquer(valeur(f.infirmierNom()), bold, 14.5, 190), bold, 14.5, NAVY_900, Alignement.CENTRE, 0);
        t.texte(x + 95, sy - 10, "Signature de l'infirmier(ère)", regular, 11.5, ARDOISE_500, Alignement.CENTRE, 0);
    }

    private void texteEnArc(Toile t, String texte, double taille, double r, double cx, double cy) {
        double total = t.largeur(texte, playfairBold, taille, 0);
        double a0 = Math.PI / 2 + (total / r) / 2, parcouru = 0;
        for (int i = 0; i < texte.length(); i++) {
            String c = String.valueOf(texte.charAt(i));
            double lc = t.largeur(c, playfairBold, taille, 0);
            double a = a0 - (parcouru + lc / 2) / r;
            parcouru += lc;
            double gx = cx + (r + 0.35 * taille) * Math.cos(a);
            double gy = cy + (r + 0.35 * taille) * Math.sin(a);
            t.caractereTourne(gx, gy, c, playfairBold, taille, TAMPON, 90 - Math.toDegrees(a));
        }
    }

    /** Coordonnées de la pharmacie (ou de MediVault à défaut). */
    private void piedDePage(Toile t, FicheSoin f) {
        t.rectangleArrondi(0, Y_PIED, PW, HAUT_PIED + 1, 0, NAVY_900, null, 0);
        String[][] elements = {
                {TELEPHONE, f.pharmacieTelephone() != null ? f.pharmacieTelephone() : "+216 71 123 456"},
                {REPERE, f.pharmacieAdresse() != null ? f.pharmacieAdresse() : "12 Avenue de la Santé, Tunis"},
                {ENVELOPPE, f.pharmacieEmail() != null ? f.pharmacieEmail() : "contact@medivault.tn"}};
        double[] largeurs = new double[3];
        double dispo = PW - 2 * MARGE - 2 * 24, somme = 0;
        for (int i = 0; i < 3; i++) {
            largeurs[i] = 35 + t.largeur(elements[i][1], regular, 12.5, 0);
            somme += largeurs[i];
        }
        if (somme > dispo) {                                  // trop long : on raccourcit le plus long des trois
            int plusLong = largeurs[0] >= largeurs[1] && largeurs[0] >= largeurs[2] ? 0 : largeurs[1] >= largeurs[2] ? 1 : 2;
            elements[plusLong][1] = t.tronquer(elements[plusLong][1], regular, 12.5, largeurs[plusLong] - 35 - (somme - dispo));
            somme -= largeurs[plusLong];
            largeurs[plusLong] = 35 + t.largeur(elements[plusLong][1], regular, 12.5, 0);
            somme += largeurs[plusLong];
        }
        double ecart = (PW - 2 * MARGE - somme) / 2, x = MARGE;
        Teinte texte = Teinte.de("#ffffff", .85f);
        for (int i = 0; i < 3; i++) {
            t.rectangleArrondi(x, Y_PIED + 16, 26, 26, 8, Teinte.de("#ffffff", .1f), null, 0);
            t.svg(elements[i][0], x + 6.5, Y_PIED + 22.5, 13, 24, texte, null, 0, null);
            t.texte(x + 35, Y_PIED + 33.5, elements[i][1], regular, 12.5, texte);
            x += largeurs[i] + ecart;
        }
    }

    // ---------------------------------------------------------------- outils

    /** Adresse sans les caractères que la police ne dessine pas (le lien GPS et le message WhatsApp gardent l'adresse complète). */
    private static String adresseLatine(String adresse, BaseFont police) {
        if (adresse == null) return null;
        String a = Toile.affichable(adresse, police)
                .replaceAll("\\s+", " ")
                .replaceAll("\\s*,\\s*(,\\s*)+", ", ")
                .replaceAll("^[\\s,·-]+|[\\s,·-]+$", "");
        return a.isBlank() ? null : a;
    }

    private static String iconeSoin(String typeSoin) {
        String t = typeSoin == null ? "" : typeSoin.toLowerCase(Locale.FRENCH);
        if (t.contains("injection")) return SERINGUE;
        if (t.contains("tension")) return POULS;
        return GOUTTE;                                     // glycémie, prise de sang
    }

    private static String libelleStatut(String statut) {
        if (statut == null) return "—";
        return switch (statut) {
            case "DEMANDEE" -> "En attente de confirmation";
            case "ACCEPTEE" -> "Confirmé";
            case "REALISEE" -> "Soin réalisé";
            case "ANNULEE" -> "Annulé";
            default -> statut;
        };
    }

    /** "tension>14/9;glycemie>1.8" -> "tension > 14/9 · glycémie > 1,8 g/L" */
    public static String seuils(String seuil) {
        List<String> parties = new ArrayList<>();
        for (String p : seuil.replace(" ", "").split(";")) {
            if (p.isBlank()) continue;
            String bas = p.toLowerCase(Locale.FRENCH);
            if (bas.startsWith("tension>")) parties.add("tension > " + p.substring(8));
            else if (bas.startsWith("glycemie>")) parties.add("glycémie > " + p.substring(9).replace('.', ',') + " g/L");
            else parties.add(p);
        }
        return String.join(" · ", parties);
    }

    private static String docteur(String nom) {
        return nom.regionMatches(true, 0, "Dr", 0, 2) ? nom : "Dr " + nom;
    }

    private static String initiales(String nom) {
        StringBuilder sb = new StringBuilder();
        for (String mot : nom.trim().split("\\s+")) {
            if (!mot.isEmpty() && Character.isLetter(mot.charAt(0)) && sb.length() < 2) sb.append(mot.charAt(0));
        }
        return sb.isEmpty() ? "P" : sb.toString().toUpperCase(Locale.FRENCH);
    }

    private static String valeur(String v) {
        return v == null || v.isBlank() ? "—" : v;
    }

    private static BaseFont police(String fichier) {
        try (InputStream in = FicheSoinPdf.class.getResourceAsStream("/fonts/" + fichier)) {
            if (in == null) throw new IllegalStateException("Police introuvable : fonts/" + fichier);
            return BaseFont.createFont(fichier, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Police illisible : fonts/" + fichier, e);
        }
    }
}
