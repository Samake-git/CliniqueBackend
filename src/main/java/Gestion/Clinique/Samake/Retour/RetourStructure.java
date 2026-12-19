package Gestion.Clinique.Samake.Retour;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Retour d'une structure à Keneyaso : un problème rencontré, une idée d'amélioration, une question. Hors des données de
 * la structure (comme les déclarations de paiement) : la plateforme les voit tous ; une structure ne voit que les siens.
 */
@Entity
@Table(name = "retour_structure", indexes = {
    @Index(name = "ix_retour_statut", columnList = "statut"),
    @Index(name = "ix_retour_structure", columnList = "structure_id")
})
@Getter
@Setter
public class RetourStructure {
    public enum Type { PROBLEME, AMELIORATION, QUESTION, AUTRE }
    public enum Urgence { FAIBLE, NORMALE, HAUTE, BLOQUANT }
    public enum Statut { NOUVEAU, EN_COURS, RESOLU, NON_RETENU }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "structure_id", nullable = false)
    private Long structureId;
    @Column(nullable = false, length = 160)
    private String structureNom;
    @Column(nullable = false)
    private Long auteurId;
    @Column(nullable = false, length = 160)
    private String auteurNom;
    @Column(length = 40)
    private String auteurRole;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Type type;
    /** Partie de l'application concernée (« Caisse », « Laboratoire »…). */
    @Column(nullable = false, length = 60)
    private String module;
    @Column(nullable = false, length = 140)
    private String titre;
    @Column(nullable = false, length = 3000)
    private String description;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Urgence urgence;
    /** Écran d'où la personne écrivait, pour reproduire le problème. */
    @Column(length = 200)
    private String page;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Statut statut = Statut.NOUVEAU;
    @Column(length = 3000)
    private String reponse;
    @Column(length = 255)
    private String reponduPar;
    private Instant reponduLe;
    @Column(nullable = false)
    private Instant creeLe;
    @Column(nullable = false)
    private Instant misAJourLe;
    /** La structure a lu la dernière réponse de Keneyaso. */
    @Column(nullable = false)
    private boolean reponseLue = true;
}
