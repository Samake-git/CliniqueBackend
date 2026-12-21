package Gestion.Clinique.Samake.Model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.Period;
import java.util.List;

@Data
@Entity
public class Patient extends Utilisateur{
    // L'identifiant est celui d'Utilisateur (héritage JOINED) : le redéclarer ici laissait celui du parent vide.
    /** Âge saisi à l'ancienne ; recalculé depuis la date de naissance à chaque enregistrement. */
    private int age;
    /** Numéro de dossier unique dans la structure (ex. KY-2026-00042), attribué à la création. */
    @Column(name = "numero_dossier", length = 20)
    private String numeroDossier;
    private LocalDate dateNaissance;
    /** Vrai quand seule l'année (ou l'âge) est connue : la date affichée est approximative. */
    private Boolean dateNaissanceEstimee;
    @Column(length = 3)
    private String groupeSanguin;
    @Column(length = 120)
    private String profession;
    @Column(length = 120)
    private String contactUrgenceNom;
    @Column(length = 30)
    private String contactUrgenceTelephone;
    @Column(length = 60)
    private String contactUrgenceLien;
    private String poids;
    private String ethenie;

    /** Identifiant et mot de passe provisoire, renvoyés une seule fois (création ou réinitialisation) pour la fiche d’accès. */
    @Transient
    private Gestion.Clinique.Samake.Service.AccesPortailPatient.Acces accesPortail;

    @Enumerated(EnumType.STRING)
    private StatusCompte status;

    @ManyToOne
    @JoinColumn(name = "Createur_id")
    @JsonIgnore
    private Utilisateur createur;

    @OneToMany(mappedBy = "patient")
    @JsonIgnore
    private List<Consultation> consultations;

    /** Âge actuel en années révolues, calculé depuis la date de naissance quand elle est connue. */
    public Integer getAgeActuel() {
        if (dateNaissance == null) return age > 0 ? age : null;
        return Period.between(dateNaissance, LocalDate.now()).getYears();
    }

    @Override
    public boolean isEnabled() {
        return status != StatusCompte.DESACTIVE;
    }

}
