package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.ReglementFacture;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;

import java.time.Instant;

/**
 * Moyen de paiement accepté par la structure à sa caisse (« Orange Money », « Wave », « Carte Visa », compte BDM…).
 * Chaque moyen se range dans une famille comptable (espèces, mobile money, carte, virement) pour le journal de caisse ;
 * son nom, son numéro et ses consignes s'affichent au caissier et sur le reçu.
 */
@Entity
@Table(name = "mode_paiement_structure")
@Getter
@Setter
public class ModePaiementStructure extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReglementFacture.Mode famille;
    @Column(nullable = false, length = 60)
    private String libelle;
    /** Bénéficiaire (ex. « Clinique Keneyaso SARL »). */
    @Column(length = 120)
    private String titulaire;
    /** Numéro marchand, téléphone, IBAN ou référence du terminal. */
    @Column(length = 120)
    private String numero;
    /** Consignes au caissier ou au patient, une par ligne. */
    @Column(length = 1000)
    private String instructions;
    /** Le caissier doit saisir la référence de la transaction (SMS, ticket TPE, avis de virement). */
    @ColumnDefault("false")
    @Column(nullable = false)
    private boolean referenceObligatoire;
    @ColumnDefault("true")
    @Column(nullable = false)
    private boolean actif = true;
    @ColumnDefault("0")
    @Column(nullable = false)
    private int ordre;
    private Instant modifieLe;
    @Column(length = 120)
    private String modifiePar;
}
