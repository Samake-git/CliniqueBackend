package Gestion.Clinique.Samake.Abonnement;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;

/**
 * Moyen de paiement publié par Keneyaso (numéro Orange Money, compte bancaire…), avec la procédure à suivre.
 * Les structures choisissent l'un d'eux pour régler leurs factures puis déclarent leur paiement.
 */
@Entity
@Table(name = "moyen_paiement_keneyaso")
@Getter
@Setter
public class MoyenPaiementKeneyaso {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaiementAbonnement.Moyen type;
    @Column(nullable = false, length = 80)
    private String libelle;
    /** Bénéficiaire affiché à la structure (ex. « Keneyaso SARL »). */
    @Column(length = 120)
    private String titulaire;
    /** Numéro marchand, téléphone ou coordonnées bancaires. */
    @Column(length = 120)
    private String numero;
    /** Procédure, une étape par ligne. */
    @Column(nullable = false, length = 2000)
    private String instructions;
    @ColumnDefault("true")
    @Column(nullable = false)
    private boolean actif = true;
    @ColumnDefault("0")
    @Column(nullable = false)
    private int ordre;
}
