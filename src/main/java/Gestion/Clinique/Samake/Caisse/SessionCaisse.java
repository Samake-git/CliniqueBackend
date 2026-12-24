package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Une session de caisse : du premier encaissement (ou de l'ouverture avec un fond) jusqu'à la clôture, où le caissier
 * compte ses billets et pièces, déclare les montants électroniques, explique les écarts et signe. La direction vise
 * ensuite la clôture. Les montants « attendus » sont figés au moment de la clôture : rien ne peut plus les modifier.
 */
@Entity
@Table(name = "session_caisse", indexes = @Index(name = "idx_session_caisse_caissier", columnList = "tenant_id, caissier_id, statut"))
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SessionCaisse extends StructureEntity {
    public enum Statut { OUVERTE, CLOTUREE, VISEE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** Numéro propre à la structure : c’est lui qu’on montre et qu’on imprime, jamais l’identifiant. */
    @Gestion.Clinique.Samake.Numerotation.NumeroStructure(Gestion.Clinique.Samake.Numerotation.GenreNumero.SESSION_CAISSE)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    @Column(name = "numero", nullable = false, updatable = false)
    private Long numero;
    @Column(name = "caissier_id", nullable = false)
    private Long caissierId;
    @Column(length = 120)
    private String caissierNom;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Statut statut = Statut.OUVERTE;
    @Column(nullable = false)
    private Instant ouverteLe;
    /** Fond de caisse (monnaie) présent à l'ouverture. */
    private long fondInitial;
    /** Ouverte par le premier encaissement (fond reporté de la session précédente) plutôt que par le caissier. */
    private boolean ouvertureAutomatique;

    // ---------------------------------------------------------------- Clôture (figée)
    private Instant clotureLe;
    /** Billetage : coupure (B10000, P500…) → nombre. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "session_caisse_billetage", joinColumns = @JoinColumn(name = "session_id"))
    @MapKeyColumn(name = "coupure", length = 8)
    @Column(name = "nombre")
    private Map<String, Integer> billetage = new LinkedHashMap<>();
    private long especesComptees;
    private long mobileDeclare;
    private long carteDeclare;
    private long virementDeclare;
    private long encaisseEspeces;
    private long encaisseMobile;
    private long encaisseCarte;
    private long encaisseVirement;
    /** Sorties d'espèces : dépenses payées par ce caissier pendant la session. */
    private long sortiesEspeces;
    private long attenduEspeces;
    private int nombreRecus;
    private int nombreAnnules;
    @Column(length = 1000)
    private String justification;
    /** Fond gardé dans le tiroir pour la session suivante ; le reste est remis (versement). */
    private long fondLaisse;
    @Column(columnDefinition = "TEXT")
    private String signatureCaissier;

    // ---------------------------------------------------------------- Visa de la direction
    private Instant viseLe;
    private Long visePar;
    @Column(length = 120)
    private String viseParNom;
    @Column(length = 1000)
    private String commentaireVisa;

    public SessionCaisse(Long caissierId, String caissierNom, long fondInitial, boolean automatique) {
        this.caissierId = caissierId;
        this.caissierNom = caissierNom;
        this.fondInitial = fondInitial;
        this.ouvertureAutomatique = automatique;
        this.ouverteLe = Instant.now();
    }

    public long ecartEspeces() { return especesComptees - attenduEspeces; }
    public long ecartElectronique() {
        return (mobileDeclare - encaisseMobile) + (carteDeclare - encaisseCarte) + (virementDeclare - encaisseVirement);
    }
    public long versement() { return especesComptees - fondLaisse; }
}
