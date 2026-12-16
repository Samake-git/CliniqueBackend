package Gestion.Clinique.Samake.Dossier;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;

import java.time.Instant;

/** Journal des changements d’accès, sans mot de passe, jeton ni contenu clinique. */
@Entity
@Table(name = "journal_acces_dossier")
public class JournalAccesDossier extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, updatable = false)
    private Long patientId;
    @Column(nullable = false, updatable = false)
    private Long auteurId;
    @Column(nullable = false, updatable = false)
    private Long medecinId;
    @Column(nullable = false, updatable = false, length = 24)
    private String action;
    @Column(nullable = false, updatable = false)
    private Instant dateAction;

    protected JournalAccesDossier() {}

    JournalAccesDossier(Long patientId, Long auteurId, Long medecinId, String action) {
        this.patientId = patientId;
        this.auteurId = auteurId;
        this.medecinId = medecinId;
        this.action = action;
        this.dateAction = Instant.now();
    }
}
