package Gestion.Clinique.Samake.Model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;

import java.util.ArrayList;
import java.util.Date;
import java.time.Instant;
import java.util.List;


@Data
@Entity
public class Analyse extends StructureEntity  {
    public enum Etape { DEMANDEE, PRELEVEE, A_VALIDER, VALIDEE, ANNULEE }
    public enum Priorite { ROUTINE, URGENT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int id;
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.ANALYSE)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;
    private String appareilUtilise;
    @Temporal(TemporalType.DATE)
    private Date dateAnalyse;
    private boolean estPaye;
    private String etat;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "consultation_id")
    private Consultation consultation;
    @Enumerated(EnumType.STRING)
    private Etape etape;
    @JsonIgnore
    private Instant preleveLe;
    @JsonIgnore
    private Long prelevePar;
    @JsonIgnore
    @Column(length = 60)
    private String codeEchantillon;
    @JsonIgnore
    @Column(length = 120)
    private String natureEchantillon;
    @JsonIgnore
    private Instant recuLe;
    @JsonIgnore
    private Long recuPar;
    @JsonIgnore
    private Integer versionRapport;
    @JsonIgnore
    @ElementCollection
    @CollectionTable(name = "analyse_evenement", joinColumns = @JoinColumn(name = "analyse_id"))
    @OrderColumn(name = "position")
    private List<EvenementLaboratoire> journal = new ArrayList<>();
    @JsonIgnore
    @Column(length = 2000)
    private String brouillonResultat;
    @JsonIgnore
    @ElementCollection
    @CollectionTable(name = "analyse_mesure", joinColumns = @JoinColumn(name = "analyse_id"))
    @OrderColumn(name = "position")
    private List<MesureLaboratoire> mesures = new ArrayList<>();
    @JsonIgnore
    private Instant saisiLe;
    @JsonIgnore
    @Column(length = 40)
    private String saisieHorodatageExact;

    public Instant getSaisiLe() {
        return saisieHorodatageExact == null ? saisiLe : Instant.parse(saisieHorodatageExact);
    }

    public void setSaisiLe(Instant instant) {
        saisiLe = instant;
        saisieHorodatageExact = instant == null ? null : instant.toString();
    }
    @JsonIgnore
    private Long saisiPar;
    @JsonIgnore
    private Instant termineLe;
    @JsonIgnore
    private Long terminePar;
    @JsonIgnore
    @Column(length = 300)
    private String motifAnnulation;
    @JsonIgnore
    private Long tarifVisite;
    /** Organisation du laboratoire : priorité, délai cible figé à la demande, bilan d’origine et renseignements cliniques. */
    @JsonIgnore
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Priorite priorite;
    @JsonIgnore
    private Instant demandeLe;
    @JsonIgnore
    private Integer delaiMinutes;
    @JsonIgnore
    @Column(length = 120)
    private String bilan;
    @JsonIgnore
    @Column(length = 300)
    private String renseignements;
    /** Appareil sur lequel le résultat a été produit (son nom est aussi gardé dans appareilUtilise). */
    @JsonIgnore
    private Long appareilId;

    public Priorite getPriorite() { return priorite == null ? Priorite.ROUTINE : priorite; }

    /**
     * Échéance de rendu : réception de l’échantillon + délai cible. Sans échantillon suivi (pas de code), le délai
     * court depuis le prélèvement ; un tube prélevé mais pas encore reçu n’a pas encore d’échéance.
     */
    public Instant getEcheance() { return echeance(preleveLe, recuLe, codeEchantillon, delaiMinutes); }

    public static Instant echeance(Instant preleveLe, Instant recuLe, String codeEchantillon, Integer delaiMinutes) {
        Instant debut = recuLe != null ? recuLe : codeEchantillon == null ? preleveLe : null;
        return debut == null || delaiMinutes == null ? null : debut.plusSeconds(delaiMinutes * 60L);
    }

    @ManyToOne
    @JoinColumn(name = "type_analyse_id", nullable = false)
    private TypeAnalyse typeAnalyse;

    @ManyToOne
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @ManyToOne
    @JoinColumn(name = "laborantin_id", nullable = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Utilisateur user;

    @ManyToOne
    @JoinColumn(name = "categorie_id")
    private CategorieAnalyse categorieAnalyse;


}
