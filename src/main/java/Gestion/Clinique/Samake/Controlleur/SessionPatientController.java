package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Service.StructureAccess;
import Gestion.Clinique.Samake.config.Acces;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Ce que l'application patient doit savoir de l'établissement : son identité et les services ouverts.
 * Les détails de l'abonnement (montants, échéance) ne sont pas exposés aux patients.
 */
@Acces(Acces.Perimetre.STRUCTURE)
@RestController
@RequestMapping("/api/patient/session")
@RequiredArgsConstructor
public class SessionPatientController {
    /** Services qui ont un sens pour le patient ; l'accueil et la pharmacie restent internes. */
    static final List<ModuleStructure> SERVICES_PATIENT =
        List.of(ModuleStructure.CONSULTATIONS, ModuleStructure.LABORATOIRE, ModuleStructure.RENDEZ_VOUS);

    private final StructureAccess structures;

    @GetMapping
    @Transactional(readOnly = true)
    public SessionPatient session() {
        Structure structure = structures.current();
        List<ServiceOuvert> services = SERVICES_PATIENT.stream()
            .filter(structure::moduleActif)
            .map(module -> new ServiceOuvert(module.name(), module.libelle(), module.description()))
            .toList();
        boolean suspendus = !structure.moduleActif(null) && (!structure.isActive() || !structure.getModules().isEmpty());
        return new SessionPatient(
            new Etablissement(structure.getNom(), structure.getTypeStructure(), structure.getAdresse(),
                structure.getTelephone(), structure.getEmail(), structure.getLogo() != null),
            services, suspendus,
            suspendus ? "Les services en ligne de " + structure.getNom()
                + " sont momentanément indisponibles. Contactez l’établissement pour plus d’informations." : null);
    }

    public record SessionPatient(Etablissement etablissement, List<ServiceOuvert> services,
                                 boolean servicesSuspendus, String message) {
    }

    public record Etablissement(String nom, String type, String adresse, String telephone, String email,
                                boolean logo) {
    }

    public record ServiceOuvert(String code, String libelle, String description) {
    }
}
