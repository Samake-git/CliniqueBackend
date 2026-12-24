package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Dossier.DossierPatientService;
import Gestion.Clinique.Samake.Dossier.IdentiteClinique;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.RoleType;
import Gestion.Clinique.Samake.Model.StatusCompte;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.Service.AccesPortailPatient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Enregistrement d'un patient depuis l'assistant, avec les mêmes règles que le formulaire « Patients » :
 * numéro de dossier KY-…, identité clinique validée (âge → date de naissance estimée), accès au portail préparé
 * (le mot de passe provisoire se réimprime depuis la fiche du patient), compte actif au rôle PATIENT.
 */
@Service
@RequiredArgsConstructor
public class InscriptionPatient {
    private final UtilisateurRepository utilisateurs;
    private final RoleRepository roles;
    private final DossierPatientService dossiers;
    private final AccesPortailPatient accesPortail;
    private final Gestion.Clinique.Samake.Journal.JournalService journal;
    private final Gestion.Clinique.Samake.HorsLigne.VisiteSeparee visites;

    /**
     * Inscription rapide à l'accueil : nom et téléphone seulement, pour ne pas faire attendre la file. Sexe, âge et
     * adresse se complètent ensuite dans la fiche du patient. Inscrit aussi sur un autre poste pendant une coupure, il garde une seule fiche.
     */
    @Transactional(timeout = 10)
    public Patient inscrireRapide(String prenom, String nom, String telephone) {
        if (Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.rejouee()) {
            dossiers.uneInscriptionALaFois();
            var deja = visites.dejaInscrit(prenom, nom, telephone);
            if (deja.isPresent()) return deja.get();
        }
        Patient p = new Patient();
        p.setPrenom(prenom);
        p.setNom(nom);
        p.setPhone(telephone == null ? "" : telephone);
        p.setAdresse("");
        dossiers.attribuerNumero(p);
        accesPortail.ouvrir(p);
        p.setStatus(StatusCompte.ACTIVE);
        RoleType role = roles.findByNom("PATIENT").orElseGet(() -> roles.save(new RoleType("PATIENT")));
        p.setRoleType(role);
        Patient cree = utilisateurs.save(p);
        journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.PATIENT, cree.getId(), "CREATION", "Inscription rapide à l'accueil (nom et téléphone)");
        return cree;
    }

    @Transactional(timeout = 10)
    public Patient inscrire(String prenom, String nom, String sexe, Integer age, String telephone, String adresse) {
        Patient p = new Patient();
        p.setPrenom(prenom);
        p.setNom(nom);
        p.setSexe(sexe);
        p.setPhone(telephone == null ? "" : telephone);
        p.setAdresse(adresse == null ? "" : adresse);
        new IdentiteClinique(null, null, age, null, null, null, null, null).appliquer(p);
        dossiers.attribuerNumero(p);
        accesPortail.ouvrir(p);
        p.setStatus(StatusCompte.ACTIVE);
        RoleType role = roles.findByNom("PATIENT").orElseGet(() -> roles.save(new RoleType("PATIENT")));
        p.setRoleType(role);
        Patient cree = utilisateurs.save(p);
        journal.tracer(Gestion.Clinique.Samake.Journal.JournalService.PATIENT, cree.getId(), "CREATION", "Fiche créée");
        return cree;
    }
}
