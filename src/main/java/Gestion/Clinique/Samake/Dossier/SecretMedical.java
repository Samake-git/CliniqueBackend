package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.ConsultationRepository;
import Gestion.Clinique.Samake.Repository.PrescriptionDetailRepository;
import Gestion.Clinique.Samake.Repository.PrescriptionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Un dossier protégé l'est aussi dans les listes de consultations et d'ordonnances : on y voit ce qu'on a écrit soi-même,
 * les dossiers auxquels on est associé, et ceux qu'aucun médecin n'a encore ouverts. L'administration ne soigne pas : elle ne
 * voit que ce que le compte a écrit lui-même (cas du directeur qui consulte aussi).
 */
@Component
@Transactional(readOnly = true)
public class SecretMedical {
    private final AccesDossierRepository acces;
    private final ConsultationRepository consultations;
    private final PrescriptionRepository prescriptions;
    private final PrescriptionDetailRepository lignes;

    public SecretMedical(AccesDossierRepository acces, ConsultationRepository consultations,
                         PrescriptionRepository prescriptions, PrescriptionDetailRepository lignes) {
        this.acces = acces;
        this.consultations = consultations;
        this.prescriptions = prescriptions;
        this.lignes = lignes;
    }

    /** Compte qui lit : les listes sont limitées à ce qu'il a le droit de voir. */
    public Long lecteur() {
        return moi().getId();
    }

    /** Faux pour l'administration, qui n'a pas à lire les visites des patients. */
    public boolean soignant() {
        Utilisateur u = moi();
        return u.getRoleType() == null || !"ADMIN".equals(u.getRoleType().getNom());
    }

    private static Utilisateur moi() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Utilisateur u)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return u;
    }

    public void consultation(int id) {
        consultations.findById(id).ifPresent(c -> verifier(c.getPatient(), c.getMedecin()));
    }

    public void prescription(Integer id) {
        if (id != null) prescriptions.findById(id).ifPresent(p -> verifier(p.getPatient(), p.getMedecin()));
    }

    public void ligne(Integer id) {
        lignes.findById(id).ifPresent(l -> prescription(l.getPrescription().getId()));
    }

    /** Pièce du dossier (certificat, lettre) : mêmes règles que les consultations. */
    public void dossier(Utilisateur patient, Utilisateur auteur) { verifier(patient, auteur); }

    public boolean lisible(Utilisateur patient, Utilisateur auteur) {
        try {
            verifier(patient, auteur);
            return true;
        } catch (ResponseStatusException refus) {
            return false;
        }
    }

    private void verifier(Utilisateur patient, Utilisateur auteur) {
        Long moi = lecteur();
        if (auteur != null && moi.equals(auteur.getId())) return;
        if (patient != null && acces.findByPatientIdAndUtilisateurId(patient.getId(), moi).isPresent()) return;
        if (!soignant()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Secret médical : l’administration ne lit pas les consultations ni les ordonnances des patients.");
        }
        if (patient != null && acces.existsByPatientId(patient.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Dossier protégé. Demandez au médecin du dossier de vous y associer.");
        }
    }
}
