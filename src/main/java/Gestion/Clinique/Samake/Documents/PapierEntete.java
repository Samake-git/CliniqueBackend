package Gestion.Clinique.Samake.Documents;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Personnel.MedecinsService;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import Gestion.Clinique.Samake.Service.FilesStorageService;
import Gestion.Clinique.Samake.Service.OrdonnanceService;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.lowagie.text.pdf.draw.LineSeparator;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Papier à en-tête de la structure : même présentation que l'ordonnance, pour les certificats, courriers et comptes rendus. */
@Component
public class PapierEntete {
    public static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRENCH);
    private static final Color VERT = new Color(15, 118, 110), GRIS = new Color(92, 112, 109), ROUGE = new Color(164, 25, 45),
            TRAIT = new Color(220, 228, 226);
    private final StructureRepository structures;
    private final FilesStorageService fichiers;

    public PapierEntete(StructureRepository structures, FilesStorageService fichiers) {
        this.structures = structures;
        this.fichiers = fichiers;
    }

    /**
     * @param lignes     informations en tableau, dans l'ordre (libellé → valeur) ; une valeur vide n'est pas imprimée
     * @param texte      corps du document, les retours à la ligne sont gardés
     * @param signataire médecin qui signe (son cachet personnel est imprimé s'il en a déposé un) ; nul : signature à la main
     * @param annulation mention imprimée en rouge quand la pièce n'est plus valable
     */
    public record Page(String titre, String numero, LocalDate date, Patient patient, Map<String, String> lignes, String texte,
                       Utilisateur signataire, String nomSignataire, String annulation) {}

    public byte[] imprimer(Page page) {
        Long id = StructureContext.id();
        Structure structure = id == null ? null : structures.findById(id).orElse(null);
        Font gras = police(FontFactory.HELVETICA_BOLD, 10.5f, Color.BLACK), normal = police(FontFactory.HELVETICA, 11, Color.BLACK),
                discret = police(FontFactory.HELVETICA, 8.5f, GRIS);
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document pdf = new Document(PageSize.A4, 50, 50, 40, 40);
        PdfWriter.getInstance(pdf, sortie);
        pdf.addTitle(page.titre() + " " + page.numero());
        pdf.open();

        PdfPTable entete = tableau(4, 1.4f);
        PdfPCell identite = cellule();
        if (structure != null) {
            identite.addElement(new Paragraph(structure.getNom(), police(FontFactory.HELVETICA_BOLD, 13, VERT)));
            ligne(identite, structure.getTypeStructure(), discret);
            ligne(identite, joindre(structure.getAdresse(), structure.getTelephone(), structure.getEmail()), discret);
            ligne(identite, structure.mentionsLegales(), discret);
        }
        entete.addCell(identite);
        PdfPCell logo = cellule();
        Image image = image(structure == null ? null : structure.getLogo(), 90, 50);
        if (image != null) {
            image.setAlignment(Element.ALIGN_RIGHT);
            logo.addElement(image);
        }
        entete.addCell(logo);
        pdf.add(entete);
        pdf.add(new LineSeparator(0.8f, 100, TRAIT, Element.ALIGN_CENTER, -4));

        PdfPTable bandeau = tableau(3, 2);
        bandeau.setSpacingBefore(8);
        PdfPCell signe = cellule();
        Utilisateur medecin = page.signataire();
        if (medecin != null) {
            signe.addElement(new Paragraph(MedecinsService.nom(medecin), police(FontFactory.HELVETICA_BOLD, 11, Color.BLACK)));
            // Beaucoup de comptes ont le rôle recopié comme spécialité.
            ligne(signe, "medecin".equalsIgnoreCase(vide(medecin.getSpecialite()) ? "" : medecin.getSpecialite().strip()) ? "Médecin" : medecin.getSpecialite(), normal);
            if (!vide(medecin.getNumeroOrdre())) ligne(signe, "Nº d’inscription à l’Ordre : " + medecin.getNumeroOrdre(), discret);
        } else ligne(signe, page.nomSignataire(), gras);
        bandeau.addCell(signe);
        PdfPCell date = cellule();
        date.addElement(droite("Le " + JOUR.format(page.date()), normal));
        date.addElement(droite(page.numero(), gras));
        bandeau.addCell(date);
        pdf.add(bandeau);

        Paragraph titre = new Paragraph(page.titre().toUpperCase(Locale.FRENCH), police(FontFactory.HELVETICA_BOLD, 15, VERT));
        titre.setAlignment(Element.ALIGN_CENTER);
        titre.setSpacingBefore(20);
        titre.setSpacingAfter(12);
        pdf.add(titre);
        if (!vide(page.annulation())) {
            Paragraph annule = new Paragraph(page.annulation(), police(FontFactory.HELVETICA_BOLD, 12, ROUGE));
            annule.setAlignment(Element.ALIGN_CENTER);
            annule.setSpacingAfter(10);
            pdf.add(annule);
        }

        PdfPTable fiche = tableau(1.5f, 4);
        Patient patient = page.patient();
        info(fiche, "Patient", joindreEspace(patient.getPrenom(), patient.getNom()), gras, normal);
        info(fiche, "Né(e) le / âge", joindre(patient.getDateNaissance() == null || Boolean.TRUE.equals(patient.getDateNaissanceEstimee())
                ? null : JOUR.format(patient.getDateNaissance()), OrdonnanceService.age(patient)), gras, normal);
        info(fiche, "Dossier", patient.getNumeroDossier(), gras, normal);
        page.lignes().forEach((libelle, valeur) -> info(fiche, libelle, valeur, gras, normal));
        pdf.add(fiche);

        for (String paragraphe : vide(page.texte()) ? new String[0] : page.texte().strip().split("\\R")) {
            Paragraph p = new Paragraph(paragraphe.isBlank() ? " " : paragraphe, normal);
            p.setLeading(17);
            p.setSpacingBefore(6);
            pdf.add(p);
        }

        PdfPTable signature = tableau(3, 2.2f);
        signature.setSpacingBefore(26);
        signature.setKeepTogether(true);
        boolean personnel = medecin != null && !vide(medecin.getCachet());
        Image cachetStructure = image(structure == null ? null : structure.getCachet(), 110, 75);
        PdfPCell etablissement = cellule();
        if (personnel && cachetStructure != null) {
            etablissement.addElement(new Paragraph("Cachet de l’établissement", discret));
            etablissement.addElement(cachetStructure);
        }
        signature.addCell(etablissement);
        PdfPCell signataire = cellule();
        signataire.addElement(new Paragraph("Signature et cachet du médecin", gras));
        Image cachet = personnel ? image(medecin.getCachet(), 120, 80) : cachetStructure;
        if (cachet != null) signataire.addElement(cachet);
        else {
            Paragraph espace = new Paragraph(" ");
            espace.setSpacingAfter(48);
            signataire.addElement(espace);
        }
        signature.addCell(signataire);
        pdf.add(signature);
        if (structure != null && !vide(structure.getPiedDePage())) {
            Paragraph pied = new Paragraph(structure.getPiedDePage(), discret);
            pied.setSpacingBefore(18);
            pdf.add(pied);
        }
        pdf.close();
        return sortie.toByteArray();
    }

    private Image image(String chemin, float largeur, float hauteur) {
        if (vide(chemin)) return null;
        try {
            var fichier = fichiers.load(chemin);
            if (fichier == null) return null;
            try (InputStream flux = fichier.getInputStream()) {
                Image image = Image.getInstance(flux.readAllBytes());
                image.scaleToFit(largeur, hauteur);
                return image;
            }
        } catch (Exception illisible) {
            return null; // Une image absente n'empêche jamais l'impression.
        }
    }

    private static Font police(String nom, float taille, Color couleur) { return FontFactory.getFont(nom, taille, couleur); }

    private static PdfPTable tableau(float... colonnes) {
        PdfPTable t = new PdfPTable(colonnes);
        t.setWidthPercentage(100);
        return t;
    }

    private static PdfPCell cellule() {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        return c;
    }

    private static Paragraph droite(String texte, Font police) {
        Paragraph p = new Paragraph(texte, police);
        p.setAlignment(Element.ALIGN_RIGHT);
        return p;
    }

    private static void ligne(PdfPCell cellule, String texte, Font police) {
        if (!vide(texte)) cellule.addElement(new Paragraph(texte, police));
    }

    private static void info(PdfPTable table, String libelle, String valeur, Font gras, Font normal) {
        if (vide(valeur)) return;
        for (PdfPCell c : List.of(new PdfPCell(new Phrase(libelle, gras)), new PdfPCell(new Phrase(valeur, normal)))) {
            c.setBorder(Rectangle.BOTTOM);
            c.setBorderColor(TRAIT);
            c.setPadding(5);
            table.addCell(c);
        }
    }

    private static String joindre(String... parties) { return String.join(" · ", Arrays.stream(parties).filter(p -> !vide(p)).toList()); }
    private static String joindreEspace(String... parties) { return String.join(" ", Arrays.stream(parties).filter(p -> !vide(p)).toList()); }
    private static boolean vide(String s) { return s == null || s.isBlank(); }
}
