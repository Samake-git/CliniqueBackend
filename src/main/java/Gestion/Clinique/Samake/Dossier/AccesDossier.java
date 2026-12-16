package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Qui peut ouvrir le dossier médical d'un patient : le médecin qui l'a ouvert le premier (propriétaire)
 * et les médecins qu'il a associés pour travailler avec lui.
 */
@Entity
@Table(name = "acces_dossier", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "patient_id", "utilisateur_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccesDossier extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "patient_id", nullable = false)
    private Long patientId;
    @Column(name = "utilisateur_id", nullable = false)
    private Long utilisateurId;
    @Column(nullable = false)
    private boolean proprietaire;
    private Long ajoutePar;
    @Column(nullable = false)
    private Instant ajouteLe;

    AccesDossier(Long patientId, Long utilisateurId, boolean proprietaire, Long ajoutePar) {
        this.patientId = patientId;
        this.utilisateurId = utilisateurId;
        this.proprietaire = proprietaire;
        this.ajoutePar = ajoutePar;
        this.ajouteLe = Instant.now();
    }

    void devenirProprietaire(boolean oui) { this.proprietaire = oui; }
}
