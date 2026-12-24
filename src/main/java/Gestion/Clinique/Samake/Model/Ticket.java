package Gestion.Clinique.Samake.Model;


import Gestion.Clinique.Samake.DTO.PatientAccueil;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import java.util.Date;



@Data
@Entity
public class Ticket extends StructureEntity  {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.TICKET)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;

    @Temporal(TemporalType.TIMESTAMP)
    private Date dateCreation; // Date de création automatique

    private String description;
    private String tel;
    private String etat; // "En attente", "Pris en charge", "Traité"
    private boolean estPaye;
    private Date datePaiement;

    @JsonIgnore
    @ManyToOne
    @JoinColumn(name = "patient_id")
    private Patient patient;

    public PatientAccueil getPatientAccueil() {
        return PatientAccueil.de(patient, tel);
    }

    @ManyToOne
    @JoinColumn(name = "motif_consultation_id", nullable = false)
    private MotifConsultation motifConsultation;

    @ManyToOne
    @JoinColumn(name = "created_by_user_id")
    private Utilisateur user; // Créé par le patient


    @JsonIgnore
    @ManyToOne
    @JoinColumn(name = "prisencharge_user_id")
    private Utilisateur medecin; // Pris en charge par le médecin

    /** Médecin demandé par le patient ou choisi par l'accueil ; il voit ce ticket en premier. */
    @JsonIgnore
    @ManyToOne
    @JoinColumn(name = "medecin_demande_id")
    private Utilisateur medecinDemande;

    @Temporal(TemporalType.TIMESTAMP)
    private Date prisEnChargeLe;

    /** Le médecin demandé, réduit à son nom pour la file d'attente. */
    public MedecinSouhaite getMedecinSouhaite() {
        return medecinDemande == null ? null
                : new MedecinSouhaite(medecinDemande.getId(), Gestion.Clinique.Samake.Personnel.MedecinsService.nom(medecinDemande));
    }

    public record MedecinSouhaite(Long id, String nom) {}

    /** Libellé de l'état, identique sur tous les écrans. */
    public String getEtatLibelle() { return EtatTicket.libelle(etat); }

    /** Médecin qui a pris le ticket : son id (pour savoir si c'est « moi ») et son nom, sans le reste de son compte. */
    public PriseEnCharge getPriseEnCharge() {
        if (medecin == null || EtatTicket.enAttente(etat)) return null;
        String nom = ((medecin.getPrenom() == null ? "" : medecin.getPrenom()) + " " + (medecin.getNom() == null ? "" : medecin.getNom())).strip();
        return new PriseEnCharge(medecin.getId(), nom.isEmpty() ? "Médecin" : nom, prisEnChargeLe);
    }

    /** Le ticket est-il pris par la personne connectée ? Sert à n'afficher les actions qu'au médecin du ticket. */
    public boolean isPrisParMoi() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return medecin != null && !EtatTicket.enAttente(etat) && auth != null && auth.getPrincipal() instanceof Utilisateur u
                && medecin.getId().equals(u.getId());
    }

    public record PriseEnCharge(Long medecinId, String medecin, Date le) {}


    /** Avancement de la visite pour la file d'accueil : triage saisi, consultation ouverte (non stockés). */
    @Transient
    private Boolean trie;
    @Transient
    private Boolean consulte;

    // Constructeur pour définir la date automatiquement à "now"
    public Ticket() {
        // Heure réelle d'arrivée, même si le ticket a été créé pendant une coupure et envoyé plus tard.
        this.dateCreation = Date.from(Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant());
    }

}
