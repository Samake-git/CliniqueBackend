package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Personnel.MedecinsService;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Date;
import java.util.List;

/** Ce que le médecin relit avant d'écrire : allergies, antécédents du dossier et dernières visites qu'il a le droit de voir. */
@RestController
@RequestMapping("/api/medecin/Consultation/patient")
@ModuleRequis(ModuleStructure.CONSULTATIONS)
public class VisitesPatientController {
    private final PatientRepository patients;
    private final ConsultationRepository consultations;
    private final AllergieRepository allergies;
    private final AntecedentRepository antecedents;
    private final SecretMedical secret;

    public VisitesPatientController(PatientRepository patients, ConsultationRepository consultations, AllergieRepository allergies,
                                    AntecedentRepository antecedents, SecretMedical secret) {
        this.patients = patients;
        this.consultations = consultations;
        this.allergies = allergies;
        this.antecedents = antecedents;
        this.secret = secret;
    }

    public record Visite(int id, Date date, String medecin, String antecedents, String note) {}
    /** masquees : visites existantes que ce compte n'a pas le droit de lire (dossier protégé). */
    public record Contexte(List<String> allergies, List<String> antecedents, List<Visite> visites, long masquees) {}

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public Contexte contexte(@PathVariable Long id) {
        Patient patient = patients.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient introuvable."));
        var visibles = consultations.duPatient(id, secret.lecteur(), secret.soignant(), PageRequest.of(0, 10));
        boolean ouvert = secret.lisible(patient, null);
        return new Contexte(
                !ouvert && !secret.soignant() ? List.of() : allergies.findByPatient_IdOrderByActiveDescIdDesc(id).stream().filter(Allergie::isActive)
                        .map(a -> a.getAgent() + (a.getReaction() == null || a.getReaction().isBlank() ? "" : " (" + a.getReaction() + ")")).toList(),
                !ouvert ? List.of() : antecedents.findByPatient_IdOrderByActifDescIdDesc(id).stream().filter(Antecedent::isActif)
                        .map(Antecedent::getLibelle).toList(),
                visibles.getContent().stream().map(c -> new Visite(c.getId(), c.getDateCreation(), MedecinsService.nom(c.getMedecin()),
                        c.getDescription(), c.getNote())).toList(),
                Math.max(0, consultations.countByPatient_Id(id) - visibles.getTotalElements()));
    }
}
