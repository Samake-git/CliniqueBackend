package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.Facture;
import Gestion.Clinique.Samake.Model.MesureLaboratoire;
import Gestion.Clinique.Samake.Model.RapportLaboratoire;
import Gestion.Clinique.Samake.Model.ReferenceLaboratoire;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Repository.AnalyseRepository;
import Gestion.Clinique.Samake.Repository.FactureRepository;
import Gestion.Clinique.Samake.Repository.RapportLaboratoireRepository;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Comptes rendus de laboratoire vus par le patient : un résultat publié n’est consultable et téléchargeable
 * qu’une fois l’analyse réglée à la caisse (facture de la visite soldée, part du tiers payant comprise).
 */
@Service
@Transactional(readOnly = true)
public class ResultatsLaboratoirePatient {
    public static final String A_REGLER = "Ce résultat est prêt. Il sera disponible ici après son règlement à la caisse.";
    private static final Color VERT = new Color(15, 118, 110);
    private static final Color GRIS = new Color(92, 112, 109);
    private static final Color ROUGE = new Color(164, 25, 45);

    private final AnalyseRepository analyses;
    private final FactureRepository factures;
    private final RapportLaboratoireRepository rapports;
    private final StructureRepository structures;
    private final FilesStorageService fichiers;

    public ResultatsLaboratoirePatient(AnalyseRepository analyses, FactureRepository factures, RapportLaboratoireRepository rapports,
                                       StructureRepository structures, FilesStorageService fichiers) {
        this.analyses = analyses;
        this.factures = factures;
        this.rapports = rapports;
        this.structures = structures;
        this.fichiers = fichiers;
    }

    /** Vrai si l’analyse figure sur la facture de sa visite et que cette facture est soldée. */
    public boolean regle(Analyse analyse) {
        Ticket ticket = analyse.getConsultation() == null ? null : analyse.getConsultation().getTicket();
        if (ticket == null || !ticket.isEstPaye()) return false;
        return factures.findByTicket_Id(ticket.getId()).map(Facture::getLignes).orElse(List.of()).stream()
                .anyMatch(ligne -> Integer.valueOf(analyse.getId()).equals(ligne.analyseId()));
    }

    /** Même réponse pour toute une liste, en une seule lecture : numéros des analyses réglées. */
    public java.util.Set<Integer> reglees(java.util.Collection<Analyse> liste) {
        return liste.isEmpty() ? java.util.Set.of() : factures.analysesReglees(liste.stream().map(Analyse::getId).toList());
    }

    public boolean regle(int analyseId) {
        return analyses.findById(analyseId).map(this::regle).orElse(false);
    }

    public List<ResultatPatient> resultats(Long patientId) {
        return analyses.findByPatient_IdAndEtapeOrderByIdDesc(patientId, Analyse.Etape.VALIDEE).stream()
                .filter(analyse -> analyse.getVersionRapport() != null)
                .map(analyse -> {
                    boolean regle = regle(analyse);
                    Instant publie = analyse.getTermineLe();
                    return new ResultatPatient(analyse.getId(), analyse.getTypeAnalyse().getNom(), publie, analyse.getVersionRapport(),
                            regle, regle ? null : analyse.getTarifVisite(), regle ? null : A_REGLER);
                }).sorted(Comparator.comparing(ResultatPatient::publieLe, Comparator.nullsLast(Comparator.reverseOrder()))).toList();
    }

    /** PDF du compte rendu en vigueur, pour le patient propriétaire et seulement après règlement. */
    public Document pdf(Long patientId, Long structureId, int analyseId) {
        Analyse analyse = analyses.findById(analyseId)
                .filter(a -> a.getPatient() != null && patientId.equals(a.getPatient().getId()))
                .filter(a -> a.getEtape() == Analyse.Etape.VALIDEE && a.getVersionRapport() != null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Résultat introuvable."));
        if (!regle(analyse)) throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, A_REGLER);
        RapportLaboratoire rapport = rapports.findByAnalyseIdAndRevision(analyseId, analyse.getVersionRapport())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Compte rendu introuvable."));
        Structure structure = structures.findById(structureId).orElse(null);
        String nom = "compte-rendu-" + analyseId + "-v" + rapport.getRevision() + ".pdf";
        return new Document(nom, imprimer(rapport, structure));
    }

    private byte[] imprimer(RapportLaboratoire rapport, Structure structure) {
        ZoneId zone = zone(structure);
        DateTimeFormatter format = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm", Locale.FRENCH).withZone(zone);
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        com.lowagie.text.Document pdf = new com.lowagie.text.Document(PageSize.A4, 42, 42, 40, 40);
        PdfWriter.getInstance(pdf, sortie);
        pdf.addTitle("Compte rendu d’analyses · " + rapport.getExamen());
        pdf.open();
        Font titre = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, VERT);
        Font gras = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 10);
        Font discret = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, GRIS);

        // En-tête : identité de la structure, logo à droite.
        PdfPTable entete = new PdfPTable(new float[]{4, 1.4f});
        entete.setWidthPercentage(100);
        PdfPCell identite = sansBord();
        if (structure != null) {
            identite.addElement(new Paragraph(valeur(structure.getNom()), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13)));
            ligne(identite, structure.getTypeStructure(), discret);
            ligne(identite, joindre(structure.getAdresse(), structure.getTelephone(), structure.getEmail()), discret);
            ligne(identite, structure.mentionsLegales(), discret);
        }
        entete.addCell(identite);
        PdfPCell logo = sansBord();
        logo.setHorizontalAlignment(Element.ALIGN_RIGHT);
        Image image = logo(structure);
        if (image != null) {
            image.scaleToFit(90, 50);
            logo.addElement(image);
        }
        entete.addCell(logo);
        pdf.add(entete);

        Paragraph intitule = new Paragraph("Compte rendu d’analyses biologiques", titre);
        intitule.setSpacingBefore(14);
        pdf.add(intitule);
        if (rapport.getRevision() > 1) {
            pdf.add(new Paragraph("Rectificatif nº " + (rapport.getRevision() - 1) + " · remplace la version précédente"
                    + (rapport.getMotifRectification() == null ? "" : " · " + rapport.getMotifRectification()), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, ROUGE)));
        }

        PdfPTable fiche = new PdfPTable(new float[]{1.3f, 3, 1.3f, 3});
        fiche.setWidthPercentage(100);
        fiche.setSpacingBefore(10);
        fiche.setSpacingAfter(12);
        info(fiche, "Patient", rapport.getPatient(), gras, normal);
        info(fiche, "Examen", rapport.getExamen(), gras, normal);
        info(fiche, "Prélevé le", date(rapport.getPreleveLe(), format), gras, normal);
        info(fiche, "Reçu le", date(rapport.getRecuLe(), format), gras, normal);
        info(fiche, "Échantillon", joindre(rapport.getNatureEchantillon(), rapport.getCodeEchantillon()), gras, normal);
        info(fiche, "Publié le", date(rapport.getPublieLe(), format), gras, normal);
        pdf.add(fiche);

        if (!rapport.getMesures().isEmpty()) {
            PdfPTable table = new PdfPTable(new float[]{3f, 1.4f, 1.7f, 2.4f, 0.7f});
            table.setWidthPercentage(100);
            table.setHeaderRows(1);
            for (String colonne : List.of("Paramètre", "Résultat", "Unité", "Valeurs de référence", "")) {
                PdfPCell cellule = new PdfPCell(new Phrase(colonne, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE)));
                cellule.setBackgroundColor(VERT);
                cellule.setPadding(5);
                cellule.setBorderColor(VERT);
                table.addCell(cellule);
            }
            for (MesureLaboratoire mesure : rapport.getMesures()) {
                ReferenceLaboratoire reference = mesure.reference();
                boolean anormal = !drapeau(mesure.classement()).isEmpty();
                Font valeur = anormal ? FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, ROUGE) : normal;
                cellule(table, reference.parametre() + (mesure.commentaire() == null || mesure.commentaire().isBlank() ? "" : "\n" + mesure.commentaire()), normal);
                cellule(table, mesure.valeur(), valeur);
                cellule(table, valeur(reference.unite()), normal);
                cellule(table, libelle(reference), discret);
                cellule(table, drapeau(mesure.classement()), valeur);
            }
            pdf.add(table);
            Paragraph legende = new Paragraph("H : au-dessus de la référence · B : en dessous · !! : valeur critique · * : hors référence", discret);
            legende.setSpacingBefore(4);
            pdf.add(legende);
        }
        if (rapport.getTexte() != null && !rapport.getTexte().isBlank()) {
            Paragraph texte = new Paragraph(rapport.getTexte(), normal);
            texte.setSpacingBefore(8);
            pdf.add(texte);
        }
        if (rapport.getConclusion() != null && !rapport.getConclusion().isBlank()) {
            Paragraph conclusion = new Paragraph();
            conclusion.setSpacingBefore(12);
            conclusion.add(new Chunk("Conclusion du biologiste\n", gras));
            conclusion.add(new Chunk(rapport.getConclusion(), normal));
            pdf.add(conclusion);
        }
        Paragraph validation = new Paragraph("Validé par " + valeur(rapport.getValidateur()) + " le " + date(rapport.getPublieLe(), format), gras);
        validation.setSpacingBefore(16);
        pdf.add(validation);
        Paragraph pied = new Paragraph((structure == null || structure.getPiedDePage() == null ? "" : structure.getPiedDePage() + "\n")
                + "Document généré le " + format.format(Instant.now()) + " · Ce compte rendu ne remplace pas l’avis de votre médecin.", discret);
        pied.setSpacingBefore(18);
        pdf.add(pied);
        pdf.close();
        return sortie.toByteArray();
    }

    private Image logo(Structure structure) {
        if (structure == null || structure.getLogo() == null) return null;
        try {
            Resource fichier = fichiers.load(structure.getLogo());
            if (fichier == null) return null;
            try (InputStream flux = fichier.getInputStream()) {
                return Image.getInstance(flux.readAllBytes());
            }
        } catch (Exception illisible) {
            return null; // Un logo absent ou illisible n’empêche jamais la remise du résultat.
        }
    }

    private static ZoneId zone(Structure structure) {
        try {
            return ZoneId.of(structure == null || structure.getFuseauHoraire() == null ? "Africa/Bamako" : structure.getFuseauHoraire());
        } catch (Exception invalide) {
            return ZoneId.of("Africa/Bamako");
        }
    }

    static String libelle(ReferenceLaboratoire r) {
        if (r.typeReference() == ReferenceLaboratoire.TypeReference.QUALITATIVE) return valeur(r.attendu());
        if (r.typeReference() != ReferenceLaboratoire.TypeReference.QUANTITATIVE) return valeur(r.norme());
        String bornes = r.borneBasse() == null ? "<= " + r.borneHaute() : r.borneHaute() == null ? ">= " + r.borneBasse() : r.borneBasse() + " à " + r.borneHaute();
        return r.contexte() == null || r.contexte().isBlank() ? bornes : bornes + "\n" + r.contexte();
    }

    private static String drapeau(ReferenceLaboratoire.Classement classement) {
        if (classement == null) return "";
        return switch (classement) {
            case DANS_REFERENCE -> "";
            case BAS -> "B";
            case HAUT -> "H";
            case HORS_REFERENCE -> "*";
            case CRITIQUE_BAS -> "B !!";
            case CRITIQUE_HAUT -> "H !!";
            case A_VERIFIER, NON_CLASSE -> "";
        };
    }

    private static PdfPCell sansBord() {
        PdfPCell cellule = new PdfPCell();
        cellule.setBorder(Rectangle.NO_BORDER);
        return cellule;
    }

    private static void ligne(PdfPCell cellule, String texte, Font police) {
        if (texte != null && !texte.isBlank()) cellule.addElement(new Paragraph(texte, police));
    }

    private static void info(PdfPTable table, String libelle, String valeur, Font gras, Font normal) {
        PdfPCell titre = new PdfPCell(new Phrase(libelle, gras));
        PdfPCell contenu = new PdfPCell(new Phrase(valeur(valeur), normal));
        for (PdfPCell cellule : List.of(titre, contenu)) {
            cellule.setBorder(Rectangle.BOTTOM);
            cellule.setBorderColor(new Color(220, 228, 226));
            cellule.setPadding(4);
            table.addCell(cellule);
        }
    }

    private static void cellule(PdfPTable table, String texte, Font police) {
        PdfPCell cellule = new PdfPCell(new Phrase(valeur(texte), police));
        cellule.setPadding(5);
        cellule.setBorderColor(new Color(220, 228, 226));
        table.addCell(cellule);
    }

    private static String date(Instant instant, DateTimeFormatter format) {
        return instant == null ? "—" : format.format(instant);
    }

    private static String joindre(String... parties) {
        return String.join(" · ", java.util.Arrays.stream(parties).filter(p -> p != null && !p.isBlank()).toList());
    }

    private static String valeur(String texte) {
        return texte == null || texte.isBlank() ? "—" : texte;
    }

    public record ResultatPatient(int id, String examen, Instant publieLe, Integer version, boolean disponible, Long montant, String message) {}
    public record Document(String nom, byte[] contenu) {}
}
