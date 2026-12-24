package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.Consultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Service.TriageService;
import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Hospitalisation.SejourRepository;
import Gestion.Clinique.Samake.Soins.ConstanteSoin;
import Gestion.Clinique.Samake.Soins.ConstanteSoinRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.Date;
import java.util.stream.Stream;
import java.util.List;

/** Dossier patient structuré : identité, allergies, antécédents, diagnostics CIM-10 et constantes. */
@Service
public class DossierPatientService {
    private static final ZoneId FUSEAU = ZoneId.of("Africa/Bamako");
    static final String PREFIXE = "KY";

    private final PatientRepository patients;
    private final AllergieRepository allergies;
    private final AntecedentRepository antecedents;
    private final DiagnosticRepository diagnostics;
    private final Cim10Repository codes;
    private final ConstanteRepository constantes;
    private final CompteurDossierRepository compteurs;
    private final ConsultationRepository consultations;
    private final ConstanteSoinRepository releves;
    private final SejourRepository sejours;

    public DossierPatientService(PatientRepository patients, AllergieRepository allergies, AntecedentRepository antecedents,
                                 DiagnosticRepository diagnostics, Cim10Repository codes, ConstanteRepository constantes,
                                 CompteurDossierRepository compteurs, ConsultationRepository consultations,
                                 ConstanteSoinRepository releves, SejourRepository sejours) {
        this.patients = patients;
        this.allergies = allergies;
        this.antecedents = antecedents;
        this.diagnostics = diagnostics;
        this.codes = codes;
        this.constantes = constantes;
        this.compteurs = compteurs;
        this.consultations = consultations;
        this.releves = releves;
        this.sejours = sejours;
    }

    /** Attribue au patient le prochain numéro de dossier de la structure (KY-2026-00042), s'il n'en a pas. */
    @Transactional
    public void attribuerNumero(Patient patient) {
        if (patient.getNumeroDossier() != null) return;
        int annee = LocalDate.now(FUSEAU).getYear();
        CompteurDossier compteur = compteurs.findByAnnee(annee)
                .orElseGet(() -> compteurs.saveAndFlush(new CompteurDossier(annee)));
        patient.setNumeroDossier(String.format("%s-%d-%05d", PREFIXE, annee, compteur.suivant()));
    }

    /** Tient le compteur de la structure jusqu'à la fin de la transaction : deux postes n'inscrivent pas le même patient au même instant. */
    @Transactional
    public void uneInscriptionALaFois() { compteurs.findByAnnee(LocalDate.now(FUSEAU).getYear()); }

    // ---------------------------------------------------------------- lecture

    @Transactional
    public Vues.Dossier consulter(Long patientId) {
        Patient patient = patient(patientId);
        if (patient.getNumeroDossier() == null) {
            attribuerNumero(patient);
            patients.save(patient);
        }
        List<Diagnostic> diags = diagnostics.findByPatient_IdOrderByDateDiagnosticDescIdDesc(patientId);
        return new Vues.Dossier(
                identite(patient),
                allergies.findByPatient_IdOrderByActiveDescIdDesc(patientId).stream().map(Vues.AllergieVue::de).toList(),
                antecedents.findByPatient_IdOrderByActifDescIdDesc(patientId).stream().map(Vues.AntecedentVue::de).toList(),
                diags.stream().map(Vues.DiagnosticVue::de).toList(),
                constantes(patientId),
                consultations.findTop20ByPatient_IdOrderByDateCreationDesc(patientId).stream()
                        .map(c -> consultation(c, diags)).toList(),
                consultations.countByPatient_Id(patientId),
                sejours.duPatient(patientId).stream().map(DossierPatientService::sejour).toList());
    }

    /**
     * Constantes du patient, du plus récent au plus ancien : triages des passages (consultation, urgences) et relevés
     * faits pendant les hospitalisations, pour que les courbes du dossier montrent toute l'évolution.
     */
    private List<TriageService.Revision> constantes(Long patientId) {
        return Stream.concat(
                        constantes.historique(patientId, PageRequest.of(0, 60)).stream().map(TriageService.Revision::new),
                        releves.findBySejour_Patient_IdOrderByPriseLeDescIdDesc(patientId, PageRequest.of(0, 200)).stream()
                                .map(DossierPatientService::releve))
                .sorted(Comparator.comparing(TriageService.Revision::dateSaisie, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private static Vues.SejourVue sejour(Sejour s) {
        return new Vues.SejourVue(s.getId(), s.getEntreeLe(), s.getSortieLe(), s.enCours(), s.getLit().getChambre().getUnite().getNom(),
                s.getLit().getChambre().getNumero(), s.getLit().getNumero(), s.getMotif(), s.getMedecinReferent(),
                s.getModeSortie() == null ? null : s.getModeSortie().name());
    }

    private static TriageService.Revision releve(ConstanteSoin c) {
        return new TriageService.Revision(0, null, c.getTemperature(), c.getTensionSystolique(), c.getTensionDiastolique(), c.getPouls(),
                c.getSaturation(), c.getCommentaire(), null, null, c.getPriseLe(), c.getAuteur(), null, null,
                c.getFrequenceRespiratoire(), c.getGlycemie(), null, "HOSPITALISATION");
    }

    @Transactional(readOnly = true)
    public List<Vues.CodeCim10> rechercherCim10(String terme) {
        String propre = Cim10.normaliser(terme == null ? "" : terme);
        if (propre.length() < 2) return List.of();
        String echappe = propre.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return codes.rechercher("%" + echappe + "%", echappe + "%", PageRequest.of(0, 15)).stream()
                .map(c -> new Vues.CodeCim10(c.getCode(), c.getLibelle(), c.getChapitre())).toList();
    }

    // ---------------------------------------------------------------- allergies

    @Transactional
    public Vues.AllergieVue ajouterAllergie(Long patientId, Demandes.Allergie demande, Utilisateur auteur) {
        Patient patient = patient(patientId);
        if (demande.categorie() == null || demande.severite() == null) throw invalide("Précisez la catégorie et la sévérité.");
        Allergie allergie = new Allergie(patient, requis(demande.agent(), 150, "Indiquez l’allergène."),
                demande.categorie(), demande.severite(), facultatif(demande.reaction(), 300), Trace.par(auteur));
        return Vues.AllergieVue.de(allergies.save(allergie));
    }

    @Transactional
    public Vues.AllergieVue retirerAllergie(Long patientId, Long id, Demandes.Motif motif) {
        Allergie allergie = allergies.findByIdAndPatient_Id(id, patientId).orElseThrow(() -> introuvable("Allergie"));
        if (!allergie.isActive()) throw conflit("Cette allergie est déjà retirée.");
        allergie.retirer(requis(motif == null ? null : motif.motif(), 300, "Indiquez le motif du retrait."));
        return Vues.AllergieVue.de(allergie);
    }

    // ---------------------------------------------------------------- antécédents

    @Transactional
    public Vues.AntecedentVue ajouterAntecedent(Long patientId, Demandes.Antecedent demande, Utilisateur auteur) {
        Patient patient = patient(patientId);
        if (demande.categorie() == null) throw invalide("Précisez la catégorie de l’antécédent.");
        String code = facultatif(demande.codeCim10(), 10);
        String libelle = facultatif(demande.libelle(), 200);
        if (code != null) {
            Cim10 cim = codes.findById(code.toUpperCase()).orElseThrow(() -> invalide("Code CIM-10 inconnu."));
            code = cim.getCode();
            if (libelle == null) libelle = cim.getLibelle();
        }
        Antecedent antecedent = new Antecedent(patient, demande.categorie(),
                requis(libelle, 200, "Décrivez l’antécédent."), code, facultatif(demande.depuis(), 40),
                facultatif(demande.precisions(), 500), Trace.par(auteur));
        return Vues.AntecedentVue.de(antecedents.save(antecedent));
    }

    @Transactional
    public Vues.AntecedentVue retirerAntecedent(Long patientId, Long id, Demandes.Motif motif) {
        Antecedent antecedent = antecedents.findByIdAndPatient_Id(id, patientId).orElseThrow(() -> introuvable("Antécédent"));
        if (!antecedent.isActif()) throw conflit("Cet antécédent est déjà retiré.");
        antecedent.retirer(requis(motif == null ? null : motif.motif(), 300, "Indiquez le motif du retrait."));
        return Vues.AntecedentVue.de(antecedent);
    }

    // ---------------------------------------------------------------- diagnostics

    @Transactional
    public Vues.DiagnosticVue ajouterDiagnostic(Long patientId, Demandes.Diagnostic demande, Utilisateur auteur) {
        Patient patient = patient(patientId);
        String code = requis(demande.code(), 10, "Choisissez un code CIM-10.").toUpperCase();
        Cim10 cim = codes.findById(code).orElseThrow(() -> invalide("Code CIM-10 inconnu."));
        Consultation consultation = null;
        if (demande.consultationId() != null) {
            consultation = consultations.findById(demande.consultationId())
                    .filter(c -> c.getPatient() != null && patientId.equals(c.getPatient().getId()))
                    .orElseThrow(() -> invalide("Cette consultation n’appartient pas au patient."));
        }
        LocalDate date = demande.date() == null ? LocalDate.now(FUSEAU) : demande.date();
        if (date.isAfter(LocalDate.now(FUSEAU))) throw invalide("La date du diagnostic ne peut pas être dans le futur.");
        Diagnostic diagnostic = new Diagnostic(patient, consultation, cim,
                demande.rang() == null ? Diagnostic.Rang.PRINCIPAL : demande.rang(),
                demande.certitude() == null ? Diagnostic.Certitude.CONFIRME : demande.certitude(),
                date, facultatif(demande.note(), 500), Trace.par(auteur));
        return Vues.DiagnosticVue.de(diagnostics.save(diagnostic));
    }

    @Transactional
    public Vues.DiagnosticVue confirmerDiagnostic(Long patientId, Long id) {
        Diagnostic diagnostic = diagnostic(patientId, id);
        if (diagnostic.getCertitude() == Diagnostic.Certitude.CONFIRME) throw conflit("Ce diagnostic est déjà confirmé.");
        diagnostic.confirmer();
        return Vues.DiagnosticVue.de(diagnostic);
    }

    @Transactional
    public Vues.DiagnosticVue annulerDiagnostic(Long patientId, Long id, Demandes.Motif motif) {
        Diagnostic diagnostic = diagnostic(patientId, id);
        diagnostic.annuler(requis(motif == null ? null : motif.motif(), 300, "Indiquez le motif de l’annulation."));
        return Vues.DiagnosticVue.de(diagnostic);
    }

    private Diagnostic diagnostic(Long patientId, Long id) {
        Diagnostic diagnostic = diagnostics.findByIdAndPatient_Id(id, patientId).orElseThrow(() -> introuvable("Diagnostic"));
        if (diagnostic.isAnnule()) throw conflit("Ce diagnostic est annulé.");
        return diagnostic;
    }

    // ---------------------------------------------------------------- outils

    private Patient patient(Long id) {
        return patients.findById(id).orElseThrow(() -> introuvable("Patient"));
    }

    private Vues.Identite identite(Patient p) {
        String photo = p.getPhotos() == null ? null : p.getPhotos().getUrl();
        return new Vues.Identite(p.getId(), p.getNumeroDossier(), p.getNom(), p.getPrenom(), p.getSexe(),
                p.getDateNaissance(), Boolean.TRUE.equals(p.getDateNaissanceEstimee()), p.getAgeActuel(),
                ageLibelle(p), p.getGroupeSanguin(), p.getProfession(), p.getPhone(), p.getEmail(), p.getAdresse(),
                p.getContactUrgenceNom(), p.getContactUrgenceTelephone(), p.getContactUrgenceLien(), photo);
    }

    /** « 12 jours », « 7 mois », « 34 ans » : en mois avant deux ans, comme en pédiatrie. */
    static String ageLibelle(Patient p) {
        if (p.getDateNaissance() == null) return p.getAge() > 0 ? p.getAge() + " ans" : null;
        Period duree = Period.between(p.getDateNaissance(), LocalDate.now(FUSEAU));
        String prefixe = Boolean.TRUE.equals(p.getDateNaissanceEstimee()) ? "≈ " : "";
        if (duree.toTotalMonths() < 1) return prefixe + duree.getDays() + (duree.getDays() > 1 ? " jours" : " jour");
        if (duree.toTotalMonths() < 24) return prefixe + duree.toTotalMonths() + " mois";
        return prefixe + duree.getYears() + " ans";
    }

    private Vues.ConsultationVue consultation(Consultation c, List<Diagnostic> diags) {
        Utilisateur medecin = c.getMedecin();
        String nom = medecin == null ? null : ((medecin.getPrenom() == null ? "" : medecin.getPrenom()) + " "
                + (medecin.getNom() == null ? "" : medecin.getNom())).strip();
        Date date = c.getDateCreation();
        List<String> codesPoses = diags.stream()
                .filter(d -> !d.isAnnule() && d.getConsultation() != null && d.getConsultation().getId() == c.getId())
                .map(Diagnostic::getCode).toList();
        return new Vues.ConsultationVue(c.getId(), date == null ? null : date.toInstant(), nom, c.getDescription(),
                c.getTicketId(), codesPoses);
    }

    private static String requis(String texte, int maximum, String message) {
        String propre = facultatif(texte, maximum);
        if (propre == null) throw invalide(message);
        return propre;
    }

    private static String facultatif(String texte, int maximum) {
        if (texte == null || texte.isBlank()) return null;
        String propre = texte.strip();
        if (propre.length() > maximum) throw invalide("Limitez ce champ à " + maximum + " caractères.");
        return propre;
    }

    private static ResponseStatusException invalide(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflit(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static ResponseStatusException introuvable(String quoi) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, quoi + " introuvable.");
    }
}
