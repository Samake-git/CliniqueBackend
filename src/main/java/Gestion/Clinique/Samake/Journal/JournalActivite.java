package Gestion.Clinique.Samake.Journal;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;

import java.time.Instant;

/**
 * Qui a fait quoi, et quand, sur une fiche patient, un ticket ou un compte. Une ligne n'est jamais modifiée ni
 * effacée ; le nom de l'auteur est figé au moment de l'action. Jamais de mot de passe ni de contenu médical.
 */
@Entity
@Table(name = "journal_activite", indexes = @Index(name = "idx_journal_objet", columnList = "objet, objet_id"))
public class JournalActivite extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, updatable = false)
    private Instant quand;
    @Column(name = "auteur_id", updatable = false)
    private Long auteurId;
    @Column(name = "auteur_nom", length = 160, updatable = false)
    private String auteurNom;
    @Column(name = "auteur_role", length = 40, updatable = false)
    private String auteurRole;
    @Column(nullable = false, length = 20, updatable = false)
    private String objet;
    @Column(name = "objet_id", nullable = false, updatable = false)
    private Long objetId;
    @Column(nullable = false, length = 40, updatable = false)
    private String action;
    @Column(length = 1000, updatable = false)
    private String detail;

    protected JournalActivite() {}

    JournalActivite(Long auteurId, String auteurNom, String auteurRole, String objet, Long objetId, String action, String detail) {
        this.quand = Instant.now();
        this.auteurId = auteurId;
        this.auteurNom = auteurNom;
        this.auteurRole = auteurRole;
        this.objet = objet;
        this.objetId = objetId;
        this.action = action;
        this.detail = detail == null || detail.length() <= 1000 ? detail : detail.substring(0, 997) + "…";
    }

    public Long getId() { return id; }
    public Instant getQuand() { return quand; }
    public Long getAuteurId() { return auteurId; }
    public String getAuteurNom() { return auteurNom; }
    public String getAuteurRole() { return auteurRole; }
    public String getObjet() { return objet; }
    public Long getObjetId() { return objetId; }
    public String getAction() { return action; }
    public String getDetail() { return detail; }
}
