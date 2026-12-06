package tn.esprit.medivault.ordonnance.services;

import com.lowagie.text.Document;
import com.lowagie.text.PageSize;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;
import tn.esprit.medivault.ordonnance.dto.LigneOrdonnanceResponseDTO;
import tn.esprit.medivault.ordonnance.dto.OrdonnanceResponseDTO;
import tn.esprit.medivault.ordonnance.services.pdf.Toile;
import tn.esprit.medivault.ordonnance.services.pdf.Toile.Alignement;
import tn.esprit.medivault.ordonnance.services.pdf.Toile.Teinte;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Génère le PDF d'une ordonnance (envoyé au patient par e-mail, téléchargeable via GET /api/ordonnances/{id}/pdf).
 * La mise en page reprend celle de la page imprimable du front (public/ordonnance-medivault.html) :
 * en-tête dégradé, carte patient, « Rp/ » et cartes médicaments, conseils, signature et tampon, pied de page.
 * Les dimensions sont en px CSS (cf. {@link Toile}). S'il y a trop de médicaments, l'ordonnance continue sur une page suivante.
 */
@Service
public class OrdonnancePdfService {

    // Palette du design web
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
    private static final Teinte VAULT = Teinte.de("#bcd4ff");
    private static final Teinte TAMPON = Teinte.de("#2563eb", .9f);

    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    // Géométrie (px)
    private static final double PW = Toile.LARGEUR;
    private static final double MARGE = 40;
    private static final double DROITE = PW - MARGE;
    private static final double HAUT_ENTETE = 150;
    private static final double HAUT_PIED = 58;
    private static final double Y_PIED = Toile.HAUTEUR - HAUT_PIED;
    private static final double BAS_SIGNATURE = Y_PIED - 22;
    private static final double HAUT_CONSEILS = 122;
    /** Limite basse des cartes médicaments sur la dernière page (place pour les conseils, la signature et le tampon). */
    private static final double LIMITE_DERNIERE_PAGE = BAS_SIGNATURE - 132 - 14 - HAUT_CONSEILS - 10;
    /** Limite basse des cartes médicaments sur une page intermédiaire. */
    private static final double LIMITE_PAGE = Y_PIED - 24;
    private static final double ECART_CARTES = 12;

    // Icônes (chemins SVG, viewBox 24 sauf mention contraire)
    private static final String LOGO_CROIX = "M16.5 10h7v6.5H30v7h-6.5V30h-7v-6.5H10v-7h6.5z"; // viewBox 40
    private static final String BOUCLIER = "M12 2l7 4v6c0 5-3.5 8.5-7 10-3.5-1.5-7-5-7-10V6z M9 12l2 2 4-4";
    private static final String CALENDRIER = "M6 5h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z M3 10h18 M8 3v4 M16 3v4";
    private static final String GELULE = "M10.5 20.5a5 5 0 0 1-7-7l6-6a5 5 0 0 1 7 7z M8.5 8.5l7 7";
    private static final String AMPOULE = "M9 18h6 M10 22h4 M12 2a7 7 0 0 0-4 12.7V17h8v-2.3A7 7 0 0 0 12 2z";
    private static final String GOUTTE = "M12 2.7C9 7 6 10.3 6 14a6 6 0 0 0 12 0c0-3.7-3-7-6-11.3z";
    private static final String COUVERTS = "M3 2v7a3 3 0 0 0 6 0V2 M6 2v20 M18 15V2a4 4 0 0 0-4 4v9h4z M18 15v7";
    private static final String POULS = "M22 12h-4l-3 9L9 3l-3 9H2";
    private static final String TELEPHONE = "M6.6 10.8a15.1 15.1 0 0 0 6.6 6.6l2.2-2.2a1 1 0 0 1 1-.25 11.4 11.4 0 0 0 3.6.57 1 1 0 0 1 1 1V20"
            + "a1 1 0 0 1-1 1A17 17 0 0 1 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.25.2 2.45.57 3.57a1 1 0 0 1-.25 1z";
    private static final String REPERE = "M12 2a7 7 0 0 0-7 7c0 5.25 7 13 7 13s7-7.75 7-13a7 7 0 0 0-7-7zm0 9.5A2.5 2.5 0 1 1 12 6.5a2.5 2.5 0 0 1 0 5z";
    private static final String ENVELOPPE = "M3 5h18a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zm9 7.2L20 7H4z";
    private static final String FILIGRANE_CROIX = "M84 48h32v36h36v32h-36v36H84v-36H48V84h36z"; // viewBox 200
    private static final String TAMPON_CROIX = "M72 46h16v11h11v16H88v11H72V73H61V57h11z"; // viewBox 160
    private static final String ETOILE = "M5 0l1.2 3.6H10L7 5.8l1.2 3.6L5 7.2 1.8 9.4 3 5.8 0 3.6h3.8z"; // viewBox 10
    private static final String SIGNATURE = "M14 62C30 52 46 30 56 10c3-6-2-7-5 2-5 18-8 34-6 42 4-8 14-22 22-26-2 7-2 12 3 11 "
            + "M36 50c30-10 58-20 92-30"; // viewBox 140
    private static final String QR = "M0 0h7v7H0zM1 1v5h5V1zM2 2h3v3H2z M22 0h7v7h-7zM23 1v5h5V1zM24 2h3v3h-3z M0 22h7v7H0zM1 23v5h5v-5zM2 24h3v3H2z "
            + "M9 0h2v2H9zM12 1h2v3h-2zM15 0h3v2h-3zM19 2h2v2h-2zM9 4h3v2H9zM14 5h2v3h-2zM17 4h2v2h-2zM10 8h2v2h-2zM0 9h2v2H0zM3 8h3v2H3z"
            + "M7 9h2v2H7zM13 9h3v2h-3zM18 8h3v2h-3zM23 9h2v2h-2zM26 8h3v2h-3zM1 12h3v2H1zM6 12h2v3H6zM9 11h3v2H9zM15 12h2v2h-2zM19 11h2v3h-2z"
            + "M22 12h3v2h-3zM27 12h2v3h-2zM0 16h2v2H0zM3 15h2v3H3zM8 16h3v2H8zM12 14h2v3h-2zM16 15h2v2h-2zM21 15h3v2h-3zM25 16h2v2h-2z"
            + "M9 19h2v3H9zM13 18h3v2h-3zM18 18h2v2h-2zM22 19h2v2h-2zM26 19h3v2h-3zM9 23h3v2H9zM14 21h2v3h-2zM17 22h3v2h-3zM22 23h2v3h-2z"
            + "M25 22h2v2h-2zM10 26h2v3h-2zM13 25h3v2h-3zM18 26h3v3h-3zM25 25h4v2h-4zM27 27h2v2h-2z"; // viewBox 29

    private final BaseFont regular;
    private final BaseFont medium;
    private final BaseFont semiBold;
    private final BaseFont bold;
    private final BaseFont extraBold;
    private final BaseFont playfairSemiBold;
    private final BaseFont playfairBold;

    public OrdonnancePdfService() {
        regular = police("PlusJakartaSans-Regular.ttf");
        medium = police("PlusJakartaSans-Medium.ttf");
        semiBold = police("PlusJakartaSans-SemiBold.ttf");
        bold = police("PlusJakartaSans-Bold.ttf");
        extraBold = police("PlusJakartaSans-ExtraBold.ttf");
        playfairSemiBold = police("PlayfairDisplay-SemiBoldItalic.ttf");
        playfairBold = police("PlayfairDisplay-BoldItalic.ttf");
    }

    /** Variante sans e-mail du patient. */
    public byte[] generer(OrdonnanceResponseDTO o, String nomPatient, String nomMedecin) {
        return generer(o, nomPatient, null, nomMedecin);
    }

    /**
     * @param nomPatient   nom complet du patient (ou son identifiant si user-service ne répond pas)
     * @param emailPatient e-mail du patient (peut être null)
     * @param nomMedecin   nom complet du médecin (ou son identifiant)
     */
    public byte[] generer(OrdonnanceResponseDTO o, String nomPatient, String emailPatient, String nomMedecin) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 0, 0, 0, 0);
        try {
            PdfWriter writer = PdfWriter.getInstance(document, sortie);
            document.addTitle("Ordonnance " + o.getCode());
            document.addAuthor(docteur(nomMedecin));
            document.addCreator("MediVault");
            document.open();
            Toile t = new Toile(writer);

            List<LigneOrdonnanceResponseDTO> lignes = o.getLignes() == null ? List.of() : o.getLignes();
            List<Double> hauteurs = new ArrayList<>();
            for (LigneOrdonnanceResponseDTO l : lignes) {
                hauteurs.add(hauteurCarte(t, l));
            }
            List<int[]> pages = paginer(hauteurs);

            for (int p = 0; p < pages.size(); p++) {
                if (p > 0) {
                    writer.setPageEmpty(false);
                    document.newPage();
                }
                boolean premiere = p == 0;
                boolean derniere = p == pages.size() - 1;
                entete(t, docteur(nomMedecin), valeur(o.getMedecinId()));
                filigrane(t);
                double y = titre(t, o, premiere, p + 1, pages.size());
                if (premiere) {
                    y = cartePatient(t, y, valeur(nomPatient), valeur(o.getPatientId()), valeur(emailPatient));
                }
                y = rp(t, y, lignes.size(), premiere);
                int[] tranche = pages.get(p);
                if (lignes.isEmpty()) {
                    t.texte(MARGE, y + 20, "Aucun médicament prescrit.", medium, 14, ARDOISE_500);
                }
                for (int i = tranche[0]; i < tranche[1]; i++) {
                    y = carteMedicament(t, y, lignes.get(i), hauteurs.get(i)) + ECART_CARTES;
                }
                if (derniere) {
                    conseils(t, y + 10);
                    signatureEtTampon(t, docteur(nomMedecin), valeur(o.getMedecinId()), valeur(o.getCode()));
                }
                piedDePage(t);
            }
        } catch (Exception e) {
            throw new IllegalStateException("PDF de l'ordonnance " + o.getCode() + " impossible à générer", e);
        } finally {
            document.close();
        }
        return sortie.toByteArray();
    }

    // ---------------------------------------------------------------- pagination

    /** Découpe les cartes en pages : [début, fin[ par page. Les conseils et la signature vont sur la dernière page. */
    private static List<int[]> paginer(List<Double> hauteurs) {
        List<int[]> pages = new ArrayList<>();
        int i = 0, n = hauteurs.size();
        do {
            double depart = debutCartes(pages.isEmpty());
            int finale = combien(hauteurs, i, depart, LIMITE_DERNIERE_PAGE);
            if (i + finale >= n) {
                pages.add(new int[]{i, n});
                break;
            }
            int intermediaire = Math.min(combien(hauteurs, i, depart, LIMITE_PAGE), n - i - 1);
            intermediaire = Math.max(1, intermediaire);
            pages.add(new int[]{i, i + intermediaire});
            i += intermediaire;
        } while (i < n);
        return pages;
    }

    private static int combien(List<Double> hauteurs, int debut, double y, double limite) {
        int k = 0;
        for (int i = debut; i < hauteurs.size(); i++) {
            if (y + hauteurs.get(i) > limite) break;
            y += hauteurs.get(i) + ECART_CARTES;
            k++;
        }
        return k;
    }

    /** Ordonnée du haut de la première carte médicament (doit correspondre à titre + cartePatient + rp). */
    private static double debutCartes(boolean premiere) {
        double y = HAUT_ENTETE + 22 + 62;
        if (premiere) y += 80 + 26;
        return y + 46;
    }

    // ---------------------------------------------------------------- blocs

    private void entete(Toile t, String medecin, String medecinId) {
        double h = HAUT_ENTETE;
        t.degradeHorizontal(0, 0, PW * 0.55 + 2, h, NAVY_900.couleur(), NAVY_700.couleur());
        t.degradeHorizontal(PW * 0.55, 0, PW * 0.45 + 1, h, NAVY_700.couleur(), BLEU_600.couleur());
        t.decoupe(0, 0, PW, h);
        Teinte cercle = Teinte.de("#ffffff", .12f);
        t.cercle(PW - 60, 0, 170, null, cercle, 1.5, null);
        t.cercle(PW - 70, 20, 110, null, cercle, 1.5, null);
        t.finDecoupe();
        t.svg("M0 34 C200 0 600 0 800 34 Z", 0, h - 34, PW, 800, BLANC, null, 0, null);

        // Logo + marque
        t.rectangleArrondi(MARGE, 30, 58, 58, 16, Teinte.de("#ffffff", .12f), Teinte.de("#ffffff", .25f), 1);
        double k = 38 / 40.0;
        t.cercle(MARGE + 29, 59, 16 * k, null, Teinte.de("#ffffff", .55f), 1.6 * k, new double[]{1 * k, 4 * k});
        t.svg(LOGO_CROIX, MARGE + 10, 40, 38, 40, BLANC, null, 0, null);
        double l = t.texte(112, 64, "Medi", extraBold, 30, BLANC);
        t.texte(112 + l, 64, "Vault", playfairSemiBold, 30, VAULT);
        t.texte(112, 84, "DOSSIER MÉDICAL SÉCURISÉ", medium, 11, Teinte.de("#ffffff", .65f), Alignement.GAUCHE, 2.5);

        // Médecin
        t.texte(DROITE, 52, t.tronquer(medecin, bold, 19, 300), bold, 19, BLANC, Alignement.DROITE, 0);
        t.texte(DROITE, 71, "MediVault", medium, 13.5, Teinte.de("#ffffff", .8f), Alignement.DROITE, 0);
        String badge = t.tronquer("Médecin ID : " + medecinId, semiBold, 12, 260);
        double lb = t.largeur(badge, semiBold, 12, 0) + 24 + 19;
        t.rectangleArrondi(DROITE - lb, 81, lb, 24, 12, Teinte.de("#ffffff", .14f), Teinte.de("#ffffff", .22f), 1);
        t.svg(BOUCLIER, DROITE - lb + 12, 87, 13, 24, null, BLANC, 2.4, null);
        t.texte(DROITE - 12, 97.5, badge, semiBold, 12, BLANC, Alignement.DROITE, 0);
    }

    private void filigrane(Toile t) {
        Teinte f = Teinte.de("#2563eb", .045f);
        double x = PW - 270, y = 420, taille = 340, k = taille / 200;
        t.cercle(x + 100 * k, y + 100 * k, 92 * k, null, f, 8 * k, null);
        t.cercle(x + 100 * k, y + 100 * k, 72 * k, null, f, 7 * k, new double[]{3 * k, 14 * k});
        t.svg(FILIGRANE_CROIX, x, y, taille, 200, f, null, 0, null);
    }

    /** Titre « Ordonnance Réf. … » et pastille des dates. Retourne le y suivant. */
    private double titre(Toile t, OrdonnanceResponseDTO o, boolean premiere, int page, int pages) {
        double y = HAUT_ENTETE + 22;
        double l = t.texte(MARGE, y + 32, premiere ? "Ordonnance" : "Ordonnance (suite)", extraBold, 32, NAVY_900, Alignement.GAUCHE, -0.8);
        double l2 = t.texte(MARGE + l + 14, y + 32, "Réf. ", medium, 12.5, ARDOISE_500);
        t.texte(MARGE + l + 14 + l2, y + 32, valeur(o.getCode()), bold, 12.5, NAVY_700);
        if (pages > 1) {
            t.texte(MARGE, y + 52, "Page " + page + " / " + pages, semiBold, 11, ARDOISE_400);
        }
        String dates = "Émise le " + date(o.getDateEmission()) + " · Expire le " + date(o.getDateExpiration());
        double ld = t.largeur(dates, semiBold, 13.5, 0) + 56;
        t.rectangleArrondi(DROITE - ld, y + 4, ld, 38, 12, BLEU_50, BLEU_100, 1);
        t.svg(CALENDRIER, DROITE - ld + 14, y + 14, 18, 24, null, BLEU_600, 2, null);
        t.texte(DROITE - 14, y + 28, dates, semiBold, 13.5, NAVY_700, Alignement.DROITE, 0);
        return y + 62;
    }

    private double cartePatient(Toile t, double y, String nom, String id, String email) {
        t.rectangleArrondi(MARGE, y, PW - 2 * MARGE, 80, 14, BLANC, ARDOISE_200, 1);
        t.disqueDegrade(85, y + 40, 23, BLEU_500.couleur(), NAVY_700.couleur());
        t.texte(85, y + 46, initiales(nom), bold, 16, BLANC, Alignement.CENTRE, 0);

        String[][] colonnes = {{"PATIENT", nom}, {"ID PATIENT", id}, {"E-MAIL", email}};
        double[] poids = {0.8, 1.0, 1.25};
        double total = PW - 2 * MARGE - 90 - 22, somme = 2.0 + 1.05, x = 130;
        for (int i = 0; i < 3; i++) {
            double largeur = total * poids[i] / somme;
            double tx = x + (i > 0 ? 11 : 0);
            double taille = i == 0 ? 15.5 : 13;
            if (i > 0) t.ligne(x - 11, y + 20, x - 11, y + 60, ARDOISE_200, 1);
            t.texte(tx, y + 33, colonnes[i][0], bold, 10.5, ARDOISE_400, Alignement.GAUCHE, 1.4);
            t.texte(tx, y + 55, t.tronquer(colonnes[i][1], semiBold, taille, largeur - 18), semiBold, taille, NAVY_900);
            x += largeur;
        }
        return y + 80 + 26;
    }

    /** Titre « Rp/ » avec le nombre de prescriptions. Retourne le haut de la première carte. */
    private double rp(Toile t, double y, int nombre, boolean premiere) {
        double l = t.texte(MARGE, y + 30, "Rp/", playfairBold, 34, BLEU_600);
        String compte = premiere ? nombre + " prescription" + (nombre > 1 ? "s" : "") : "suite des prescriptions";
        double lc = t.texte(DROITE, y + 24, compte, semiBold, 12, ARDOISE_500, Alignement.DROITE, 0);
        t.degradeHorizontal(MARGE + l + 14, y + 19, DROITE - lc - 14 - (MARGE + l + 14), 1, ARDOISE_200.couleur(), BLANC.couleur());
        return y + 46;
    }

    private double hauteurCarte(Toile t, LigneOrdonnanceResponseDTO l) {
        return 104 + 19 * (lignesPosologie(t, l).size() - 1);
    }

    private List<String> lignesPosologie(Toile t, LigneOrdonnanceResponseDTO l) {
        double largeur = DROITE - 24 - (MARGE + 24 + 44 + 16);
        return t.lignes(valeur(l.getPosologie()), regular, 14, largeur, 2);
    }

    /** Carte d'un médicament. Retourne son bas. */
    private double carteMedicament(Toile t, double y, LigneOrdonnanceResponseDTO l, double h) {
        double largeurCarte = PW - 2 * MARGE;
        t.rectangleArrondi(MARGE, y, largeurCarte, h, 14, BLANC, ARDOISE_200, 1);
        t.decoupeArrondie(MARGE, y, largeurCarte, h, 14);
        t.rectangleArrondi(MARGE, y, 4, h, 0, BLEU_500, null, 0);
        t.finDecoupe();
        t.rectangleArrondi(MARGE + 24, y + 16, 44, 44, 12, BLEU_50, null, 0);
        t.svg(GELULE, MARGE + 35, y + 27, 22, 24, null, BLEU_600, 2, null);

        double tx = MARGE + 24 + 44 + 16;
        String etiquette = "ID " + (l.getMedicamentId() == null ? "—" : l.getMedicamentId());
        double le = t.largeur(etiquette, bold, 12, 0) + 18;
        String nom = t.tronquer(valeur(l.getNomMedicament()), bold, 17, DROITE - 24 - tx - le - 10);
        double ln = t.texte(tx, y + 33, nom, bold, 17, NAVY_900);
        t.rectangleArrondi(tx + ln + 10, y + 19, le, 20, 6, ARDOISE_100, null, 0);
        t.texte(tx + ln + 19, y + 33, etiquette, bold, 12, NAVY_700);

        List<String> posologie = lignesPosologie(t, l);
        for (int i = 0; i < posologie.size(); i++) {
            t.texte(tx, y + 55 + 19 * i, posologie.get(i), regular, 14, ARDOISE_500);
        }
        double yc = y + 68 + 19 * (posologie.size() - 1), x = tx;
        int duree = l.getDureeJours();
        String[][] pastilles = {
                {"Quantité : " + l.getQuantite(), "bleu"},
                {"Durée : " + duree + " jour" + (duree > 1 ? "s" : ""), "vert"}};
        for (String[] p : pastilles) {
            boolean bleu = p[1].equals("bleu");
            double lp = t.largeur(p[0], semiBold, 12, 0) + 20;
            t.rectangleArrondi(x, yc, lp, 22, 11, bleu ? BLEU_50 : VERT_50, null, 0);
            t.texte(x + 10, yc + 15, p[0], semiBold, 12, bleu ? BLEU_600 : VERT_600);
            x += lp + 8;
        }
        return y + h;
    }

    private void conseils(Toile t, double y) {
        t.rectangleArrondi(MARGE, y, PW - 2 * MARGE, HAUT_CONSEILS, 14, BLEU_50, BLEU_100, 1);
        t.svg(AMPOULE, MARGE + 22, y + 16, 18, 24, null, BLEU_600, 2.2, null);
        t.texte(MARGE + 48, y + 30, "CONSEILS", bold, 14, NAVY_700, Alignement.GAUCHE, 1.2);
        String[] icones = {GOUTTE, COUVERTS, POULS};
        String[] textes = {"Boire beaucoup d'eau.", "Prendre les médicaments après les repas.",
                "Consulter en cas d'aggravation des symptômes."};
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

    private void signatureEtTampon(Toile t, String medecin, String medecinId, String code) {
        double sy = BAS_SIGNATURE;
        // Code de l'ordonnance (motif décoratif, comme sur la page imprimable du front)
        t.rectangleArrondi(MARGE, sy - 74, 74, 74, 10, BLANC, ARDOISE_200, 1);
        t.svg(QR, MARGE + 6, sy - 68, 62, 29, NAVY_900, null, 0, null);
        t.texte(126, sy - 46, "Ordonnance vérifiable", bold, 12.5, NAVY_700);
        t.texte(126, sy - 29, "Code : " + code, regular, 11.5, ARDOISE_500);
        t.texte(126, sy - 12, "À présenter à votre pharmacie.", regular, 11.5, ARDOISE_500);

        // Tampon rond, tourné de -8° comme dans le design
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

        // Signature manuscrite et nom du médecin
        double x = sx - 6 - 200;
        t.svg(SIGNATURE, x + 30, sy - 110, 140, 140, null, NAVY_700, 1.8, null);
        t.cercle(x + 30 + 96, sy - 110 + 8, 1.2, NAVY_700, null, 0, null);
        t.ligne(x, sy - 46, x + 200, sy - 46, ARDOISE_200, 1);
        t.texte(x + 100, sy - 27, t.tronquer(medecin, bold, 14.5, 220), bold, 14.5, NAVY_900, Alignement.CENTRE, 0);
        t.texte(x + 100, sy - 10, t.tronquer("Médecin prescripteur · ID " + medecinId, regular, 11.5, 240), regular, 11.5,
                ARDOISE_500, Alignement.CENTRE, 0);
    }

    /** Texte écrit le long du bas d'un cercle (centre cx, cy ; rayon r), lisible de gauche à droite. */
    private void texteEnArc(Toile t, String texte, double taille, double r, double cx, double cy) {
        double total = t.largeur(texte, playfairBold, taille, 0);
        double a0 = Math.PI / 2 + (total / r) / 2, parcouru = 0;
        for (int i = 0; i < texte.length(); i++) {
            String c = String.valueOf(texte.charAt(i));
            double lc = t.largeur(c, playfairBold, taille, 0);
            double a = a0 - (parcouru + lc / 2) / r;
            parcouru += lc;
            double rot = 90 - Math.toDegrees(a);
            // Décale la ligne de base vers l'extérieur pour centrer la lettre sur le cercle
            double gx = cx + (r + 0.35 * taille) * Math.cos(a);
            double gy = cy + (r + 0.35 * taille) * Math.sin(a);
            t.caractereTourne(gx, gy, c, playfairBold, taille, TAMPON, rot);
        }
    }

    private void piedDePage(Toile t) {
        t.rectangleArrondi(0, Y_PIED, PW, HAUT_PIED + 1, 0, NAVY_900, null, 0);
        String[][] elements = {{TELEPHONE, "+216 71 123 456"}, {REPERE, "12 Avenue de la Santé, Tunis"},
                {ENVELOPPE, "contact@medivault.tn"}};
        double[] largeurs = new double[3];
        double somme = 0;
        for (int i = 0; i < 3; i++) {
            largeurs[i] = 35 + t.largeur(elements[i][1], regular, 12.5, 0);
            somme += largeurs[i];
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

    private static BaseFont police(String fichier) {
        try (InputStream in = OrdonnancePdfService.class.getResourceAsStream("/fonts/" + fichier)) {
            if (in == null) throw new IllegalStateException("Police introuvable : fonts/" + fichier);
            return BaseFont.createFont(fichier, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Police illisible : fonts/" + fichier, e);
        }
    }

    private static String docteur(String nom) {
        String n = valeur(nom);
        return n.regionMatches(true, 0, "Dr", 0, 2) ? n : "Dr " + n;
    }

    private static String initiales(String nom) {
        StringBuilder sb = new StringBuilder();
        for (String mot : nom.trim().split("\\s+")) {
            if (!mot.isEmpty() && Character.isLetter(mot.charAt(0)) && sb.length() < 2) sb.append(mot.charAt(0));
        }
        return sb.isEmpty() ? "P" : sb.toString().toUpperCase(Locale.FRENCH);
    }

    private static String date(String iso) {
        if (iso == null || iso.isBlank()) return "—";
        try {
            return LocalDate.parse(iso.length() > 10 ? iso.substring(0, 10) : iso).format(FORMAT_DATE);
        } catch (RuntimeException e) {
            return iso;
        }
    }

    private static String valeur(String v) {
        return v == null || v.isBlank() ? "—" : v;
    }
}
