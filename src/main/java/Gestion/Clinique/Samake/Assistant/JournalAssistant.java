package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Trace d'un échange avec l'assistant, rattachée à la structure. Par conception, elle ne contient ni le message,
 * ni le nom du patient, ni aucune valeur extraite : seulement qui (identifiant interne), quoi (intention, statut),
 * la confiance, la durée, les types d'informations reconnues et les identifiants internes des objets traités.
 */
@Entity
@Table(name = "journal_assistant", indexes = @Index(name = "idx_journal_assistant_date", columnList = "horodatage"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JournalAssistant extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long utilisateurId;
    @Column(length = 40)
    private String role;
    @Column(length = 30)
    private String intention;
    @Column(length = 30)
    private String statut;
    private Double confiance;
    private long dureeMs;
    @Column(length = 120)
    private String entites;
    @Column(length = 140)
    private String objets;
    private boolean suspect;
    private Instant horodatage;

    public JournalAssistant(Long utilisateurId, String role, String intention, String statut, Double confiance, long dureeMs,
                            String entites, String objets, boolean suspect) {
        this.utilisateurId = utilisateurId;
        this.role = role;
        this.intention = intention;
        this.statut = statut;
        this.confiance = confiance;
        this.dureeMs = dureeMs;
        this.entites = entites;
        this.objets = objets;
        this.suspect = suspect;
        this.horodatage = Instant.now();
    }
}
