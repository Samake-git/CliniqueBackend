package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Dossier.Allergie;
import Gestion.Clinique.Samake.Dossier.AllergieRepository;
import Gestion.Clinique.Samake.Dossier.ConstanteRepository;
import Gestion.Clinique.Samake.Model.Consultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Prescription;
import Gestion.Clinique.Samake.Model.PrescriptionDetail;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Triage;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.LotPharmacieRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.PrescriptionDetailRepository;
import Gestion.Clinique.Samake.Repository.PrescriptionRepository;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.lowagie.text.pdf.draw.LineSeparator;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Ordonnance conforme aux règles de rédaction : prescripteur identifié (nº d’Ordre), patient identifié (âge, sexe,
 * poids, allergies), médicament en DCI avec dosage, forme, voie, posologie, durée et quantité, mentions
 * « non substituable » et renouvellement, signature et cachet juste après la dernière ligne.
 */
@Service
@Transactional(readOnly = true)
public class OrdonnanceService {
    private static final Color VERT = new Color(15, 118, 110);
    private static final Color GRIS = new Color(92, 112, 109);
    private static final Color ROUGE = new Color(164, 25, 45);
    private static final Color TRAIT = new Color(220, 228, 226);

    /** Familles d’allergie médicamenteuse : une allergie à la famille vaut pour chacun de ses membres. */
    private static final Map<String, List<String>> FAMILLES = Map.of(
            "penicilline", List.of("amoxicilline", "ampicilline", "cloxacilline", "oxacilline", "penicilline", "benzathine",
                    "benzylpenicilline", "phenoxymethylpenicilline", "augmentin", "clavulanique"),
            "sulfamide", List.of("cotrimoxazole", "sulfamethoxazole", "sulfadoxine", "sulfadiazine", "bactrim"),
            "ains", List.of("ibuprofene", "diclofenac", "ketoprofene", "piroxicam", "indometacine", "acetylsalicylique",
                    "aspirine", "naproxene", "meloxicam"),
            "cephalosporine", List.of("ceftriaxone", "cefixime", "cefuroxime", "cefalexine", "cefotaxime", "cefadroxil"),
            "quinolone", List.of("ciprofloxacine", "ofloxacine", "levofloxacine", "norfloxacine"));

    private final PrescriptionRepository prescriptions;
    private final PrescriptionDetailRepository lignes;
    private final PatientRepository patients;
    private final ConsultationRepository consultations;
    private final UtilisateurRepository utilisateurs;
    private final AllergieRepository allergies;
    private final ConstanteRepository constantes;
    private final LotPharmacieRepository lots;
    private final Gestion.Clinique.Samake.Repository.MedicamentRepository catalogue;
    private final StructureRepository structures;
    private final FilesStorageService fichiers;

    public OrdonnanceService(PrescriptionRepository prescriptions, PrescriptionDetailRepository lignes, PatientRepository patients,
                             ConsultationRepository consultations, UtilisateurRepository utilisateurs, AllergieRepository allergies,
                             ConstanteRepository constantes, LotPharmacieRepository lots, StructureRepository structures,
                             FilesStorageService fichiers, Gestion.Clinique.Samake.Repository.MedicamentRepository catalogue) {
        this.catalogue = catalogue;
        this.prescriptions = prescriptions;
        this.lignes = lignes;
        this.patients = patients;
        this.consultations = consultations;
        this.utilisateurs = utilisateurs;
        this.allergies = allergies;
        this.constantes = constantes;
        this.lots = lots;
        this.structures = structures;
        this.fichiers = fichiers;
    }

    public record Contexte(Long patientId, String patient, String numeroDossier, String age, Integer ageAnnees, String sexe,
                           Double poids, String poidsSource, List<String> allergies, List<String> allergiesMedicamenteuses) {}
    public record Alerte(String niveau, String message) {}
    /** presentation : conditionnement vendu (« Boîte de 20 », « Flacon de 100 ml ») pour calculer ce que le patient achète. */
    public record Medicament(String nom, String forme, String voie, String source, Long stock, String presentation) {}
    public record Requete(Long patientId, Integer consultationId, String commentaire, Double poids, List<PrescriptionDetail> lignes) {}
    public record Document(String nom, byte[] contenu) {}

    /** Ce que le prescripteur doit voir avant d’écrire : âge, poids le plus récent, allergies actives. */
    public Contexte contexte(Long patientId) {
        Patient patient = patients.findById(patientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient introuvable."));
        Double poids = null;
        String source = null;
        List<Triage> releves = constantes.historique(patientId, PageRequest.of(0, 5));
        for (Triage triage : releves) {
            if (triage.getPoids() != null) {
                poids = triage.getPoids();
                source = "Triage du " + DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneId.of("Africa/Bamako")).format(triage.getDateSaisie());
                break;
            }
        }
        if (poids == null) {
            poids = nombre(patient.getPoids());
            if (poids != null) source = "Dossier patient";
        }
        List<Allergie> actives = allergies.findByPatient_IdOrderByActiveDescIdDesc(patientId).stream().filter(Allergie::isActive).toList();
        return new Contexte(patient.getId(), (valeur(patient.getPrenom()) + " " + valeur(patient.getNom())).trim(), patient.getNumeroDossier(),
                age(patient), patient.getAgeActuel(), patient.getSexe(), poids, source,
                actives.stream().map(a -> a.getAgent() + (a.getReaction() == null || a.getReaction().isBlank() ? "" : " (" + a.getReaction() + ")")).toList(),
                actives.stream().filter(a -> a.getCategorie() == Allergie.Categorie.MEDICAMENT || a.getCategorie() == Allergie.Categorie.AUTRE)
                        .map(Allergie::getAgent).toList());
    }

    /** Contrôles avant signature : allergie connue, doublon, poids manquant chez l’enfant. N’empêche pas la prescription. */
    public List<Alerte> alertes(Long patientId, Double poids, List<String> noms) {
        Contexte contexte = contexte(patientId);
        List<Alerte> alertes = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        for (String nom : noms == null ? List.<String>of() : noms) {
            if (nom == null || nom.isBlank()) continue;
            String dci = dci(nom);
            if (!vus.add(dci)) alertes.add(new Alerte("ATTENTION", "« " + nom.trim() + " » figure deux fois sur l’ordonnance."));
            for (String agent : contexte.allergiesMedicamenteuses()) {
                if (allergique(agent, nom)) {
                    alertes.add(new Alerte("DANGER", "Allergie connue à « " + agent + " » : vérifiez « " + nom.trim() + " »."));
                }
            }
        }
        Double poidsRetenu = poids != null ? poids : contexte.poids();
        if (contexte.ageAnnees() != null && contexte.ageAnnees() < 15 && poidsRetenu == null) {
            alertes.add(new Alerte("ATTENTION", "Enfant de moins de 15 ans : indiquez son poids, la dose en dépend."));
        }
        return alertes;
    }

    /** Ordonnance complète en une seule étape, depuis la liste ou depuis une consultation. */
    @Transactional
    public Prescription creer(Requete requete) {
        if (requete == null || requete.patientId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez le patient.");
        }
        Patient patient = patients.findById(requete.patientId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient introuvable."));
        List<PrescriptionDetail> details = requete.lignes() == null ? List.of() : requete.lignes().stream()
                .filter(l -> l != null && l.getNomMedicament() != null && !l.getNomMedicament().isBlank()).toList();
        if (details.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ajoutez au moins un médicament.");
        for (PrescriptionDetail ligne : details) {
            if (vide(ligne.getDosage()) || vide(ligne.getFrequence()) || vide(ligne.getDuree())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Indiquez la dose, la fréquence et la durée de « " + ligne.getNomMedicament().trim() + " ».");
            }
        }
        if (requete.consultationId() != null) {
            Consultation consultation = consultations.findById(requete.consultationId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Consultation introuvable."));
            if (consultation.getPatient() == null || !patient.getId().equals(consultation.getPatient().getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cette consultation concerne un autre patient.");
            }
        }
        Prescription prescription = new Prescription();
        prescription.setPatient(patient);
        prescription.setMedecin(connecte());
        prescription.setDatePrescription(Date.from(Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant()));
        prescription.setConsultationId(requete.consultationId());
        prescription.setCommentaire(vide(requete.commentaire()) ? null : requete.commentaire().trim());
        prescription.setPoidsPatient(requete.poids() != null ? requete.poids() : contexte(patient.getId()).poids());
        List<PrescriptionDetail> enregistrees = new ArrayList<>();
        Map<String, String> presentations = new HashMap<>();
        for (Medicament m : medicaments()) if (m.presentation() != null) presentations.putIfAbsent(cle(m.nom()), m.presentation());
        for (PrescriptionDetail ligne : details) {
            ligne.setId(0);
            ligne.setNomMedicament(ligne.getNomMedicament().trim());
            // Saisie abrégée (« 1 comp », « 3 », « 3 ») écrite en toutes lettres ; quantité à acheter calculée si absente.
            Posologie.completer(ligne, presentations.get(cle(ligne.getNomMedicament())));
            ligne.setPrescription(prescription);
            enregistrees.add(ligne);
        }
        prescription.setPrescriptionDetails(enregistrees);
        return prescriptions.save(prescription);
    }

    /** Suggestions de saisie : produits en stock d’abord (la pharmacie les reconnaîtra), puis l’historique, puis la liste de base. */
    public List<Medicament> medicaments() {
        Map<String, Medicament> resultat = new LinkedHashMap<>();
        Set<String> couvertes = new HashSet<>();
        for (Object[] ligne : lots.produitsDisponibles(LocalDate.now())) {
            String nom = (String) ligne[0];
            Medicament base = MedicamentsEssentiels.chercher(nom);
            // « Amoxicilline 500 » en stock remplace « Amoxicilline 500 mg » de la liste : la pharmacie reconnaîtra le nom.
            if (base != null) couvertes.add(cle(base.nom()));
            resultat.putIfAbsent(cle(nom), new Medicament(nom, base == null ? null : base.forme(),
                    base == null ? null : base.voie(), "STOCK", ((Number) ligne[2]).longValue(), (String) ligne[1]));
        }
        // Fiches du catalogue de la pharmacie, même sans stock : nom exact connu du pharmacien.
        for (var fiche : catalogue.findByActifTrueAndNomContainingIgnoreCaseOrderByNomAscIdAsc("", PageRequest.of(0, 500))) {
            Medicament base = MedicamentsEssentiels.chercher(fiche.getNom());
            if (base != null) couvertes.add(cle(base.nom()));
            resultat.putIfAbsent(cle(fiche.getNom()), new Medicament(fiche.getNom(), fiche.getForme() != null ? fiche.getForme()
                    : base == null ? null : base.forme(), base == null ? null : base.voie(), "CATALOGUE", 0L, fiche.getPresentation()));
        }
        for (Object[] ligne : lignes.medicamentsPrescrits(PageRequest.of(0, 200))) {
            String nom = (String) ligne[0];
            resultat.putIfAbsent(cle(nom), new Medicament(nom, (String) ligne[1], (String) ligne[2], "HISTORIQUE", null, null));
        }
        for (Medicament base : MedicamentsEssentiels.LISTE) if (!couvertes.contains(cle(base.nom()))) resultat.putIfAbsent(cle(base.nom()), base);
        return List.copyOf(resultat.values());
    }

    public Document pdf(int id, Long structureId) {
        Prescription prescription = prescriptions.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordonnance introuvable."));
        List<PrescriptionDetail> details = lignes.findByPrescriptionId(id);
        if (details.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette ordonnance ne contient encore aucun médicament.");
        Structure structure = structureId == null ? null : structures.findById(structureId).orElse(null);
        return new Document("ordonnance-" + id + ".pdf", imprimer(prescription, details, structure));
    }

    private byte[] imprimer(Prescription prescription, List<PrescriptionDetail> details, Structure structure) {
        ZoneId zone = zone(structure);
        DateTimeFormatter jour = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRENCH).withZone(zone);
        Patient patient = prescription.getPatient();
        Contexte contexte = patient == null ? null : contexte(patient.getId());
        Utilisateur medecin = prescription.getMedecin();
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        com.lowagie.text.Document pdf = new com.lowagie.text.Document(PageSize.A4, 46, 46, 38, 38);
        PdfWriter.getInstance(pdf, sortie);
        pdf.addTitle("Ordonnance nº " + prescription.getNumero());
        pdf.open();
        Font gras = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 10);
        Font discret = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, GRIS);

        // En-tête : structure à gauche, logo à droite.
        PdfPTable entete = new PdfPTable(new float[]{4, 1.4f});
        entete.setWidthPercentage(100);
        PdfPCell identite = sansBord();
        if (structure != null) {
            identite.addElement(new Paragraph(valeur(structure.getNom()), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13, VERT)));
            ligne(identite, structure.getTypeStructure(), discret);
            ligne(identite, joindre(structure.getAdresse(), structure.getTelephone(), structure.getEmail()), discret);
            ligne(identite, structure.mentionsLegales(), discret);
        }
        entete.addCell(identite);
        PdfPCell logo = sansBord();
        logo.setHorizontalAlignment(Element.ALIGN_RIGHT);
        Image image = image(structure == null ? null : structure.getLogo());
        if (image != null) {
            image.scaleToFit(90, 50);
            image.setAlignment(Element.ALIGN_RIGHT);
            logo.addElement(image);
        }
        entete.addCell(logo);
        pdf.add(entete);
        pdf.add(trait());

        // Prescripteur à gauche, date et numéro à droite.
        PdfPTable bandeau = new PdfPTable(new float[]{3, 2});
        bandeau.setWidthPercentage(100);
        PdfPCell prescripteur = sansBord();
        if (medecin != null) {
            prescripteur.addElement(new Paragraph("Dr " + joindreEspace(medecin.getPrenom(), medecin.getNom()), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11)));
            ligne(prescripteur, medecin.getSpecialite(), normal);
            ligne(prescripteur, vide(medecin.getNumeroOrdre()) ? null : "Nº d’inscription à l’Ordre : " + medecin.getNumeroOrdre(), normal);
            ligne(prescripteur, medecin.getPhone(), discret);
        } else {
            // Ancienne ordonnance dont le médecin a été perdu : la place est laissée pour l’écrire à la main.
            ligne(prescripteur, "Prescripteur : ........................................", normal);
        }
        bandeau.addCell(prescripteur);
        PdfPCell date = sansBord();
        Paragraph le = new Paragraph("Le " + (prescription.getDatePrescription() == null ? jour.format(Instant.now())
                : jour.format(Instant.ofEpochMilli(prescription.getDatePrescription().getTime()))), normal);
        le.setAlignment(Element.ALIGN_RIGHT);
        date.addElement(le);
        Paragraph numero = new Paragraph("Ordonnance nº " + String.format("%06d", prescription.getNumero()), gras);
        numero.setAlignment(Element.ALIGN_RIGHT);
        date.addElement(numero);
        bandeau.addCell(date);
        bandeau.setSpacingBefore(6);
        pdf.add(bandeau);

        // Patient.
        PdfPTable fiche = new PdfPTable(new float[]{1.1f, 3, 1, 2});
        fiche.setWidthPercentage(100);
        fiche.setSpacingBefore(12);
        if (contexte != null) {
            info(fiche, "Patient", contexte.patient(), gras, normal);
            info(fiche, "Dossier", contexte.numeroDossier(), gras, normal);
            info(fiche, "Âge", contexte.age(), gras, normal);
            info(fiche, "Sexe", libelleSexe(contexte.sexe()), gras, normal);
            Double poids = prescription.getPoidsPatient() != null ? prescription.getPoidsPatient() : contexte.poids();
            info(fiche, "Poids", poids == null ? null : formatPoids(poids) + " kg", gras, normal);
            info(fiche, "Allergies", contexte.allergies().isEmpty() ? "Aucune allergie enregistrée" : String.join(", ", contexte.allergies()),
                    gras, contexte.allergies().isEmpty() ? normal : FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, ROUGE));
        }
        pdf.add(fiche);

        Paragraph titre = new Paragraph("ORDONNANCE", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 15, VERT));
        titre.setAlignment(Element.ALIGN_CENTER);
        titre.setSpacingBefore(14);
        titre.setSpacingAfter(8);
        pdf.add(titre);

        int rang = 0;
        for (PrescriptionDetail ligne : details) {
            rang++;
            Paragraph medicament = new Paragraph();
            medicament.setSpacingBefore(7);
            medicament.add(new Chunk(rang + ". " + ligne.getNomMedicament(), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11)));
            String forme = joindre(ligne.getForme(), vide(ligne.getVoie()) ? null : "voie " + ligne.getVoie().toLowerCase(Locale.FRENCH));
            if (!forme.isEmpty()) medicament.add(new Chunk("   " + forme, discret));
            pdf.add(medicament);
            Paragraph posologie = new Paragraph(posologie(ligne), normal);
            posologie.setIndentationLeft(14);
            pdf.add(posologie);
            if (!vide(ligne.getInstructions())) {
                Paragraph instructions = new Paragraph(Posologie.consigne(ligne.getInstructions()), FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 10));
                instructions.setIndentationLeft(14);
                pdf.add(instructions);
            }
            String aAcheter = !vide(ligne.getQuantite()) ? ligne.getQuantite()
                    : Posologie.quantite(Posologie.dose(ligne.getDosage(), ligne.getForme()), Posologie.frequence(ligne.getFrequence()),
                        Posologie.duree(ligne.getDuree()), null, ligne.getForme());
            if (!vide(aAcheter)) {
                Paragraph achat = new Paragraph();
                achat.setIndentationLeft(14);
                achat.add(new Chunk("À acheter : ", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, VERT)));
                achat.add(new Chunk(aAcheter, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10)));
                pdf.add(achat);
            }
            List<String> mentions = new ArrayList<>();
            if (Boolean.TRUE.equals(ligne.getNonSubstituable())) mentions.add("NON SUBSTITUABLE");
            int renouvellements = ligne.getRenouvellements() == null ? 0 : ligne.getRenouvellements();
            mentions.add(renouvellements > 0 ? "À renouveler " + renouvellements + " fois" : "Non renouvelable");
            Paragraph suite = new Paragraph(String.join(" · ", mentions), FontFactory.getFont(FontFactory.HELVETICA, 9, GRIS));
            suite.setIndentationLeft(14);
            pdf.add(suite);
        }
        if (!vide(prescription.getCommentaire())) {
            Paragraph conseils = new Paragraph();
            conseils.setSpacingBefore(12);
            conseils.add(new Chunk("Recommandations : ", gras));
            conseils.add(new Chunk(prescription.getCommentaire(), normal));
            pdf.add(conseils);
        }

        // Clôture juste après la dernière ligne : rien ne peut être ajouté sous la signature.
        Paragraph cloture = new Paragraph("Ordonnance de " + rang + " médicament" + (rang > 1 ? "s" : "") + " · fin de la prescription",
                FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8.5f, GRIS));
        cloture.setSpacingBefore(10);
        pdf.add(cloture);
        PdfPTable signature = new PdfPTable(new float[]{3, 2.2f});
        signature.setWidthPercentage(100);
        signature.setSpacingBefore(6);
        signature.setKeepTogether(true);
        // Cachet de la structure à gauche, cachet personnel du médecin sous sa signature.
        PdfPCell etablissement = sansBord();
        Image cachetStructure = image(structure == null ? null : structure.getCachet());
        boolean cachetPersonnel = medecin != null && !vide(medecin.getCachet());
        if (cachetPersonnel && cachetStructure != null) {
            etablissement.addElement(new Paragraph("Cachet de l’établissement", discret));
            cachetStructure.scaleToFit(110, 75);
            etablissement.addElement(cachetStructure);
        }
        signature.addCell(etablissement);
        PdfPCell signataire = sansBord();
        signataire.addElement(new Paragraph("Signature et cachet du prescripteur", gras));
        Image cachet = cachetPersonnel ? image(medecin.getCachet()) : cachetStructure;
        if (cachet != null) {
            cachet.scaleToFit(120, 80);
            signataire.addElement(cachet);
        } else {
            Paragraph espace = new Paragraph(" ");
            espace.setSpacingAfter(48);
            signataire.addElement(espace);
        }
        signature.addCell(signataire);
        pdf.add(signature);

        Paragraph pied = new Paragraph((structure == null || vide(structure.getPiedDePage()) ? "" : structure.getPiedDePage() + "\n")
                + "Respectez les doses et la durée du traitement. En cas de réaction inhabituelle, arrêtez et consultez.", discret);
        pied.setSpacingBefore(16);
        pdf.add(pied);
        pdf.close();
        return sortie.toByteArray();
    }

    /** « 1 comprimé, 3 fois par jour, pendant 5 jours ». */
    static String posologie(PrescriptionDetail ligne) {
        List<String> parties = new ArrayList<>();
        if (!vide(ligne.getDosage())) parties.add(Posologie.dose(ligne.getDosage(), ligne.getForme()));
        if (!vide(ligne.getFrequence())) parties.add(Posologie.frequence(ligne.getFrequence()));
        if (!vide(ligne.getDuree())) {
            String duree = Posologie.duree(ligne.getDuree());
            parties.add(duree.toLowerCase(Locale.FRENCH).startsWith("pendant") ? duree : "pendant " + duree);
        }
        return String.join(", ", parties);
    }

    static boolean allergique(String agent, String medicament) {
        String a = normaliser(agent);
        String m = normaliser(medicament);
        if (a.isBlank() || m.isBlank()) return false;
        String dci = dci(medicament);
        if (m.contains(a) || (dci.length() >= 4 && a.contains(dci))) return true;
        for (Map.Entry<String, List<String>> famille : FAMILLES.entrySet()) {
            boolean agentDeLaFamille = a.contains(famille.getKey()) || famille.getValue().stream().anyMatch(a::contains);
            if (agentDeLaFamille && famille.getValue().stream().anyMatch(m::contains)) return true;
        }
        return false;
    }

    /** Premier mot significatif du nom : la DCI le plus souvent. */
    static String dci(String nom) {
        String n = normaliser(nom);
        for (String mot : n.split("[^a-z]+")) if (mot.length() >= 3) return mot;
        return n;
    }

    static String normaliser(String texte) {
        if (texte == null) return "";
        return Normalizer.normalize(texte, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    private static String cle(String nom) {
        return normaliser(nom).replaceAll("\\s+", " ");
    }

    public static String age(Patient patient) {
        if (patient.getDateNaissance() != null) {
            Period periode = Period.between(patient.getDateNaissance(), LocalDate.now());
            String texte = periode.getYears() >= 2 ? periode.getYears() + " ans"
                    : periode.toTotalMonths() >= 1 ? periode.toTotalMonths() + " mois" : jours(Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(patient.getDateNaissance(), LocalDate.now())));
            return Boolean.TRUE.equals(patient.getDateNaissanceEstimee()) ? texte + " (estimé)" : texte;
        }
        return patient.getAge() > 0 ? patient.getAge() + " ans" : null;
    }

    /** Cachet personnel du prescripteur connecté : PNG de 2 Mo maximum, distinct du cachet de la structure. */
    @Transactional
    public void enregistrerCachet(org.springframework.web.multipart.MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty() || fichier.getSize() > 2_000_000 || !"image/png".equals(fichier.getContentType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image PNG de 2 Mo maximum requise.");
        }
        try (InputStream contenu = fichier.getInputStream()) {
            if (!Arrays.equals(contenu.readNBytes(8), new byte[]{(byte) 137, 80, 78, 71, 13, 10, 26, 10})) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fichier PNG invalide.");
            }
        } catch (java.io.IOException illisible) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image illisible.");
        }
        Utilisateur medecin = connecte();
        medecin.setCachet(fichiers.save(fichier));
        utilisateurs.save(medecin);
    }

    @Transactional
    public void retirerCachet() {
        Utilisateur medecin = connecte();
        medecin.setCachet(null);
        utilisateurs.save(medecin);
    }

    public Resource cachet() {
        Utilisateur medecin = connecte();
        return vide(medecin.getCachet()) ? null : fichiers.load(medecin.getCachet());
    }

    private Utilisateur connecte() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return utilisateurs.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session expirée."));
    }

    private Image image(String chemin) {
        if (chemin == null) return null;
        try {
            Resource fichier = fichiers.load(chemin);
            if (fichier == null) return null;
            try (InputStream flux = fichier.getInputStream()) {
                return Image.getInstance(flux.readAllBytes());
            }
        } catch (Exception illisible) {
            return null; // Une image absente n’empêche jamais l’impression de l’ordonnance.
        }
    }

    private static ZoneId zone(Structure structure) {
        try {
            return ZoneId.of(structure == null || structure.getFuseauHoraire() == null ? "Africa/Bamako" : structure.getFuseauHoraire());
        } catch (Exception invalide) {
            return ZoneId.of("Africa/Bamako");
        }
    }

    private static Double nombre(String texte) {
        if (texte == null) return null;
        try {
            double valeur = Double.parseDouble(texte.replace(',', '.').replaceAll("[^0-9.]", ""));
            return valeur > 0 ? valeur : null;
        } catch (NumberFormatException illisible) {
            return null;
        }
    }

    private static String formatPoids(double poids) {
        return poids == Math.rint(poids) ? String.valueOf((long) poids) : String.valueOf(poids).replace('.', ',');
    }

    private static LineSeparator trait() {
        LineSeparator trait = new LineSeparator(0.8f, 100, TRAIT, Element.ALIGN_CENTER, -4);
        return trait;
    }

    private static PdfPCell sansBord() {
        PdfPCell cellule = new PdfPCell();
        cellule.setBorder(Rectangle.NO_BORDER);
        return cellule;
    }

    private static void ligne(PdfPCell cellule, String texte, Font police) {
        if (!vide(texte)) cellule.addElement(new Paragraph(texte, police));
    }

    private static void info(PdfPTable table, String libelle, String valeur, Font gras, Font normal) {
        PdfPCell titre = new PdfPCell(new Phrase(libelle, gras));
        PdfPCell contenu = new PdfPCell(new Phrase(valeur == null || valeur.isBlank() ? "—" : valeur, normal));
        for (PdfPCell cellule : List.of(titre, contenu)) {
            cellule.setBorder(Rectangle.BOTTOM);
            cellule.setBorderColor(TRAIT);
            cellule.setPadding(4);
            table.addCell(cellule);
        }
    }

    private static String joindre(String... parties) {
        return String.join(" · ", Arrays.stream(parties).filter(p -> !vide(p)).toList());
    }

    private static String joindreEspace(String... parties) {
        return String.join(" ", Arrays.stream(parties).filter(p -> !vide(p)).toList());
    }

    private static boolean vide(String texte) {
        return texte == null || texte.isBlank();
    }

    private static String valeur(String texte) {
        return texte == null ? "" : texte;
    }

    /** « Femme » / « Homme » en toutes lettres, même pour les anciennes fiches en « F » / « M ». */
    public static String libelleSexe(String sexe) {
        String s = sexe == null ? "" : sexe.trim().toUpperCase(Locale.FRENCH);
        if (s.equals("F") || s.equals("FEMME")) return "Femme";
        if (s.equals("M") || s.equals("H") || s.equals("HOMME")) return "Homme";
        return null;
    }

    private static String jours(long n) { return n + (n > 1 ? " jours" : " jour"); }
}
