package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne;
import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Consigne de soins laissée par le médecin à l'équipe : un message vocal, un texte, ou les deux. L'équipe l'écoute, dit
 * si elle a compris ou demande une précision, puis note que le soin est fait. Chaque étape garde son auteur et son heure,
 * et les réponses de chacun se suivent dans l'échange ({@link ConsigneSoinMessage}).
 * Le son est rangé à part ({@link ConsigneSoinAudio}) pour que les listes restent légères.
 */
@Entity
@Table(name = "consigne_soin")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsigneSoin extends StructureEntity {
    public enum Etat { A_ECOUTER, COMPRISE, A_PRECISER, FAITE, ANNULEE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;
    /** Séjour en cours, quand le patient est hospitalisé ; nul pour un patient vu en consultation. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sejour_id")
    private Sejour sejour;
    @Column(name = "consultation_id")
    private Integer consultationId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Etat etat;
    @Column(nullable = false)
    private boolean urgente;
    @Column(length = 1000)
    private String texte;
    /** Durée du message vocal ; nulle si la consigne est seulement écrite. */
    @Column(name = "duree_secondes")
    private Integer dureeSecondes;
    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;
    @Column(nullable = false)
    private Long auteur;
    @Column(name = "auteur_nom", length = 120)
    private String auteurNom;
    @Column(name = "ecoutee_le")
    private Instant ecouteeLe;
    @Column(name = "ecoutee_par")
    private Long ecouteePar;
    @Column(name = "ecoutee_par_nom", length = 120)
    private String ecouteeParNom;
    @Column(name = "faite_le")
    private Instant faiteLe;
    @Column(name = "faite_par")
    private Long faitePar;
    @Column(name = "faite_par_nom", length = 120)
    private String faiteParNom;
    @Column(name = "annulee_le")
    private Instant annuleeLe;
    @Column(name = "motif_annulation", length = 300)
    private String motifAnnulation;

    ConsigneSoin(Patient patient, Sejour sejour, Integer consultationId, boolean urgente, String texte, Integer dureeSecondes,
                 Long auteur, String auteurNom) {
        this.patient = patient;
        this.sejour = sejour;
        this.consultationId = consultationId;
        this.urgente = urgente;
        this.texte = texte;
        this.dureeSecondes = dureeSecondes;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.etat = Etat.A_ECOUTER;
        this.creeLe = SaisieHorsLigne.maintenant();
    }

    public boolean ouverte() { return etat != Etat.FAITE && etat != Etat.ANNULEE; }

    void repondre(boolean comprise, Long par, String nom) {
        this.etat = comprise ? Etat.COMPRISE : Etat.A_PRECISER;
        this.ecouteeLe = SaisieHorsLigne.maintenant();
        this.ecouteePar = par;
        this.ecouteeParNom = nom;
    }

    /** Le médecin vient de préciser sa consigne : l'équipe doit l'écouter de nouveau avant de faire le soin. */
    void preciser() { this.etat = Etat.A_ECOUTER; }

    void faire(Long par, String nom) {
        Instant maintenant = SaisieHorsLigne.maintenant();
        if (ecouteeLe == null) {
            this.ecouteeLe = maintenant;
            this.ecouteePar = par;
            this.ecouteeParNom = nom;
        }
        this.etat = Etat.FAITE;
        this.faiteLe = maintenant;
        this.faitePar = par;
        this.faiteParNom = nom;
    }

    void annuler(String motif) {
        this.etat = Etat.ANNULEE;
        this.annuleeLe = SaisieHorsLigne.maintenant();
        this.motifAnnulation = motif;
    }
}
