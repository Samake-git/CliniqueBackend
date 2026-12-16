package Gestion.Clinique.Samake.Auth;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;

import java.time.Instant;

/**
 * Une personne a signalé un mot de passe oublié. Le lien envoyé par e-mail (s'il y en a un) n'est jamais stocké :
 * seule son empreinte SHA-256 l'est, valable 30 minutes et une seule fois.
 */
@Entity
@Table(name = "demande_mot_de_passe", indexes = @Index(name = "idx_demande_mdp_jeton", columnList = "jeton_empreinte"))
public class DemandeMotDePasse extends StructureEntity {
    public enum Statut { EN_ATTENTE, TRAITEE, EXPIREE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "utilisateur_id", nullable = false, updatable = false)
    private Long utilisateurId;
    @Column(nullable = false)
    private Instant demandeLe;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Statut statut = Statut.EN_ATTENTE;
    @Column(name = "jeton_empreinte", length = 64)
    private String jetonEmpreinte;
    private Instant jetonExpireLe;
    private boolean courrielEnvoye;
    private Instant traiteeLe;
    @Column(length = 200)
    private String traitement;

    protected DemandeMotDePasse() {}

    DemandeMotDePasse(Long utilisateurId) {
        this.utilisateurId = utilisateurId;
        this.demandeLe = Instant.now();
    }

    void renouveler() { this.demandeLe = Instant.now(); }
    void jeton(String empreinte, Instant expire, boolean envoye) {
        this.jetonEmpreinte = empreinte;
        this.jetonExpireLe = expire;
        this.courrielEnvoye = envoye;
    }
    void clore(String comment) {
        this.statut = Statut.TRAITEE;
        this.traiteeLe = Instant.now();
        this.traitement = comment == null || comment.length() <= 200 ? comment : comment.substring(0, 200);
        this.jetonEmpreinte = null;
        this.jetonExpireLe = null;
    }

    public Long getId() { return id; }
    public Long getUtilisateurId() { return utilisateurId; }
    public Instant getDemandeLe() { return demandeLe; }
    public Statut getStatut() { return statut; }
    public Instant getJetonExpireLe() { return jetonExpireLe; }
    public boolean isCourrielEnvoye() { return courrielEnvoye; }
}
