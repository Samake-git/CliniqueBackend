package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne;
import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Une réponse dans l'échange autour d'une consigne : l'équipe parle au médecin, ou le médecin précise ce qu'il a demandé. */
@Entity
@Table(name = "consigne_soin_message")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsigneSoinMessage extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "consigne_id", nullable = false)
    private ConsigneSoin consigne;
    /** Vrai si un médecin parle à l'équipe ; faux si l'équipe parle au médecin. */
    @Column(name = "du_medecin", nullable = false)
    private boolean duMedecin;
    @Column(length = 500)
    private String texte;
    /** Durée du message vocal ; nulle si la réponse est seulement écrite. */
    @Column(name = "duree_secondes")
    private Integer dureeSecondes;
    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;
    @Column(nullable = false)
    private Long auteur;
    @Column(name = "auteur_nom", length = 120)
    private String auteurNom;
    /** Moment où le médecin a pris connaissance de la réponse de l'équipe. */
    @Column(name = "lu_le")
    private Instant luLe;

    ConsigneSoinMessage(ConsigneSoin consigne, boolean duMedecin, String texte, Integer dureeSecondes, Long auteur, String auteurNom) {
        this.consigne = consigne;
        this.duMedecin = duMedecin;
        this.texte = texte;
        this.dureeSecondes = dureeSecondes;
        this.auteur = auteur;
        this.auteurNom = auteurNom;
        this.creeLe = SaisieHorsLigne.maintenant();
    }

    void lu() { if (luLe == null) luLe = SaisieHorsLigne.maintenant(); }
}
