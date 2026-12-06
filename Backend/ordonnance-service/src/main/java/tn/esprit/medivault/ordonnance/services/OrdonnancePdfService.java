package tn.esprit.medivault.ordonnance.services;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.lowagie.text.pdf.draw.LineSeparator;
import org.springframework.stereotype.Service;
import tn.esprit.medivault.ordonnance.dto.LigneOrdonnanceResponseDTO;
import tn.esprit.medivault.ordonnance.dto.OrdonnanceResponseDTO;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Génère le PDF d'une ordonnance (envoyé au patient par e-mail, téléchargeable via GET /api/ordonnances/{id}/pdf). */
@Service
public class OrdonnancePdfService {

    private static final Color BLEU = new Color(29, 78, 216);
    private static final Color GRIS = new Color(100, 116, 139);
    private static final Color FOND_ENTETE = new Color(239, 246, 255);
    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final Font titre = new Font(Font.HELVETICA, 20, Font.BOLD, BLEU);
    private final Font sousTitre = new Font(Font.HELVETICA, 10, Font.NORMAL, GRIS);
    private final Font libelle = new Font(Font.HELVETICA, 10, Font.BOLD, Color.DARK_GRAY);
    private final Font texte = new Font(Font.HELVETICA, 10, Font.NORMAL, Color.BLACK);
    private final Font entete = new Font(Font.HELVETICA, 10, Font.BOLD, BLEU);
    private final Font note = new Font(Font.HELVETICA, 8, Font.ITALIC, GRIS);

    /**
     * @param nomPatient nom complet du patient (ou son identifiant si user-service ne répond pas)
     * @param nomMedecin nom complet du médecin (ou son identifiant)
     */
    public byte[] generer(OrdonnanceResponseDTO o, String nomPatient, String nomMedecin) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 50, 50, 50, 50);
        try {
            PdfWriter.getInstance(document, sortie);
            document.addTitle("Ordonnance " + o.getCode());
            document.addCreator("MediVault");
            document.open();

            document.add(new Paragraph("MediVault", titre));
            document.add(new Paragraph("Ordonnance médicale", sousTitre));
            document.add(new Chunk(new LineSeparator(1f, 100f, BLEU, Element.ALIGN_CENTER, -4f)));
            document.add(espace(12));

            PdfPTable infos = new PdfPTable(new float[]{1.3f, 2.7f});
            infos.setWidthPercentage(100);
            ligneInfo(infos, "N° d'ordonnance", o.getCode());
            ligneInfo(infos, "Patient", nomPatient);
            ligneInfo(infos, "Médecin", "Dr " + nomMedecin);
            ligneInfo(infos, "Date d'émission", date(o.getDateEmission()));
            ligneInfo(infos, "Valable jusqu'au", date(o.getDateExpiration()));
            document.add(infos);
            document.add(espace(16));

            document.add(new Paragraph("Traitement prescrit", libelle));
            document.add(espace(6));
            document.add(tableauMedicaments(o.getLignes()));
            document.add(espace(30));

            Paragraph signature = new Paragraph("Dr " + nomMedecin, libelle);
            signature.setAlignment(Element.ALIGN_RIGHT);
            document.add(signature);
            document.add(espace(40));

            document.add(new Paragraph("Document généré automatiquement par MediVault. "
                    + "Présentez cette ordonnance (ou son code " + o.getCode() + ") à votre pharmacie.", note));
        } catch (DocumentException e) {
            throw new IllegalStateException("PDF de l'ordonnance " + o.getCode() + " impossible à générer", e);
        } finally {
            document.close();
        }
        return sortie.toByteArray();
    }

    private PdfPTable tableauMedicaments(List<LigneOrdonnanceResponseDTO> lignes) {
        PdfPTable table = new PdfPTable(new float[]{3f, 3.5f, 1.3f, 1.2f});
        table.setWidthPercentage(100);
        for (String colonne : List.of("Médicament", "Posologie", "Durée", "Quantité")) {
            PdfPCell cellule = new PdfPCell(new Phrase(colonne, entete));
            cellule.setBackgroundColor(FOND_ENTETE);
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        if (lignes == null || lignes.isEmpty()) {
            PdfPCell vide = new PdfPCell(new Phrase("Aucun médicament", texte));
            vide.setColspan(4);
            vide.setPadding(6);
            table.addCell(vide);
            return table;
        }
        for (LigneOrdonnanceResponseDTO l : lignes) {
            table.addCell(cellule(valeur(l.getNomMedicament())));
            table.addCell(cellule(valeur(l.getPosologie())));
            table.addCell(cellule(l.getDureeJours() + " j"));
            table.addCell(cellule(String.valueOf(l.getQuantite())));
        }
        return table;
    }

    private void ligneInfo(PdfPTable table, String cle, String val) {
        PdfPCell c1 = new PdfPCell(new Phrase(cle, libelle));
        PdfPCell c2 = new PdfPCell(new Phrase(valeur(val), texte));
        for (PdfPCell c : List.of(c1, c2)) {
            c.setBorder(PdfPCell.NO_BORDER);
            c.setPaddingBottom(5);
            table.addCell(c);
        }
    }

    private PdfPCell cellule(String contenu) {
        PdfPCell c = new PdfPCell(new Phrase(contenu, texte));
        c.setPadding(6);
        return c;
    }

    private static Paragraph espace(float hauteur) {
        Paragraph p = new Paragraph(" ");
        p.setSpacingAfter(hauteur - 10);
        return p;
    }

    private static String date(String iso) {
        try {
            return LocalDate.parse(iso).format(FORMAT_DATE);
        } catch (RuntimeException e) {
            return valeur(iso);
        }
    }

    private static String valeur(String v) {
        return v == null || v.isBlank() ? "—" : v;
    }
}
