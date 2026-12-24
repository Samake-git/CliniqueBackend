package Gestion.Clinique.Samake.Documents;

import Gestion.Clinique.Samake.Dossier.SecretMedical;
import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Personnel.MedecinsService;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static Gestion.Clinique.Samake.Documents.PapierEntete.JOUR;
import static Gestion.Clinique.Samake.Personnel.MedecinsService.ZONE;

/** Certificats, repos médicaux, attestations et lettres de référence. */
@Service
@Transactional(readOnly = true)
public class DocumentsMedicauxService {
    private final DocumentMedicalRepository documents;
    private final PatientRepository patients;
    private final ConsultationRepository consultations;
    private final UtilisateurRepository utilisateurs;
    private final SecretMedical secret;
    private final PapierEntete papier;
    private final JournalService journal;

    public DocumentsMedicauxService(DocumentMedicalRepository documents, PatientRepository patients, ConsultationRepository consultations,
                                    UtilisateurRepository utilisateurs, SecretMedical secret, PapierEntete papier, JournalService journal) {
        this.documents = documents;
        this.patients = patients;
        this.consultations = consultations;
        this.utilisateurs = utilisateurs;
        this.secret = secret;
        this.papier = papier;
        this.journal = journal;
    }

    public record Demande(DocumentMedical.Type type, Long patientId, Integer consultationId, String destinataire, String texte,
                          LocalDate debut, Integer jours) {}
    public record Piece(Long id, DocumentMedical.Type type, String libelle, Instant creeLe, String medecin, boolean lesMiens, String destinataire,
                        String texte, LocalDate debut, LocalDate fin, Integer jours, boolean annule, String motifAnnulation) {}

    public List<Piece> duPatient(Long patientId, Long moi) {
        return documents.findTop50ByPatient_IdOrderByIdDesc(patientId).stream()
                .filter(d -> secret.lisible(d.getPatient(), d.getMedecin())).map(d -> piece(d, moi)).toList();
    }

    @Transactional
    public Piece creer(Demande demande, Long auteurId) {
        Utilisateur medecin = utilisateurs.findById(auteurId).orElseThrow();
        if (!MedecinsService.consulte(medecin)) {
            throw erreur(HttpStatus.FORBIDDEN, "Seul un médecin peut signer un certificat ou une lettre.");
        }
        if (demande.type() == null || demande.patientId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le patient et le type de document.");
        Patient patient = patients.findById(demande.patientId()).filter(Patient::isEnabled)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        if (demande.consultationId() != null) {
            var consultation = consultations.findById(demande.consultationId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation introuvable."));
            if (!consultation.getPatient().getId().equals(patient.getId())) {
                throw erreur(HttpStatus.CONFLICT, "Cette consultation concerne un autre patient.");
            }
        }
        String texte = demande.texte() == null ? "" : demande.texte().strip();
        if (texte.isEmpty()) throw erreur(HttpStatus.BAD_REQUEST, "Écrivez le texte du document.");
        if (texte.length() > 4000) throw erreur(HttpStatus.BAD_REQUEST, "Le texte est trop long (4 000 caractères au plus).");
        LocalDate debut = null;
        Integer jours = null;
        if (demande.type() == DocumentMedical.Type.ARRET_TRAVAIL) {
            debut = demande.debut() == null ? LocalDate.now(ZONE) : demande.debut();
            jours = demande.jours();
            if (jours == null || jours < 1 || jours > 365) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le nombre de jours de repos (1 à 365).");
            if (debut.isBefore(LocalDate.now(ZONE).minusDays(30)) || debut.isAfter(LocalDate.now(ZONE).plusDays(30))) {
                throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez la date de début du repos : elle est à plus de 30 jours d’aujourd’hui.");
            }
        }
        String destinataire = demande.destinataire() == null || demande.destinataire().isBlank() ? null : demande.destinataire().strip();
        if (destinataire != null && destinataire.length() > 200) throw erreur(HttpStatus.BAD_REQUEST, "Le destinataire est trop long.");
        if (destinataire == null && demande.type() == DocumentMedical.Type.REFERENCE) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez à qui s’adresse la lettre (médecin, service ou hôpital).");
        }
        DocumentMedical document = documents.saveAndFlush(new DocumentMedical(demande.type(), patient, medecin, demande.consultationId(),
                destinataire, texte, debut, jours));
        journal.tracer(JournalService.PATIENT, patient.getId(), "DOCUMENT", document.getType().libelle() + " nº " + document.getNumero());
        return piece(document, auteurId);
    }

    /** Seul le signataire annule sa pièce. */
    @Transactional
    public Piece annuler(Long id, String motif, Long auteurId) {
        DocumentMedical document = lire(id);
        if (!document.getMedecin().getId().equals(auteurId)) throw erreur(HttpStatus.FORBIDDEN, "Seul le médecin qui a signé peut annuler ce document.");
        if (document.getAnnuleLe() == null) {
            if (motif == null || motif.isBlank() || motif.strip().length() > 300) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez pourquoi vous annulez ce document.");
            document.annuler(motif.strip());
            journal.tracer(JournalService.PATIENT, document.getPatient().getId(), "DOCUMENT",
                    document.getType().libelle() + " nº " + document.getNumero() + " annulé");
        }
        return piece(document, auteurId);
    }

    public byte[] pdf(Long id) {
        DocumentMedical d = lire(id);
        Map<String, String> lignes = new LinkedHashMap<>();
        lignes.put("Destinataire", d.getDestinataire());
        if (d.getJours() != null) {
            lignes.put("Repos", d.getJours() + (d.getJours() > 1 ? " jours" : " jour") + ", du " + JOUR.format(d.getDebut()) + " au "
                    + JOUR.format(fin(d)) + " inclus");
            lignes.put("Reprise le", JOUR.format(fin(d).plusDays(1)));
        }
        return papier.imprimer(new PapierEntete.Page(d.getType().libelle(), "Nº " + String.format("%06d", d.getNumero()),
                d.getCreeLe().atZone(ZONE).toLocalDate(), d.getPatient(), lignes, d.getTexte(), d.getMedecin(), null,
                d.getAnnuleLe() == null ? null : "DOCUMENT ANNULÉ le " + JOUR.format(d.getAnnuleLe().atZone(ZONE))));
    }

    private DocumentMedical lire(Long id) {
        DocumentMedical document = documents.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Document introuvable."));
        secret.dossier(document.getPatient(), document.getMedecin());
        return document;
    }

    private static LocalDate fin(DocumentMedical d) { return d.getDebut() == null ? null : d.getDebut().plusDays(d.getJours() - 1L); }

    private static Piece piece(DocumentMedical d, Long moi) {
        return new Piece(d.getId(), d.getType(), d.getType().libelle(), d.getCreeLe(), MedecinsService.nom(d.getMedecin()),
                d.getMedecin().getId().equals(moi), d.getDestinataire(), d.getTexte(), d.getDebut(), fin(d), d.getJours(),
                d.getAnnuleLe() != null, d.getMotifAnnulation());
    }

    private static ResponseStatusException erreur(HttpStatus code, String message) { return new ResponseStatusException(code, message); }
}
