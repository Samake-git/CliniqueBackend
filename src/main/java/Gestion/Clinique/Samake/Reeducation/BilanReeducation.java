package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Bilan kinésithérapique (initial, intermédiaire ou final) : mesures comparables d'un bilan à l'autre. */
@Entity
@Table(name = "bilan_reeducation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BilanReeducation extends StructureEntity {

    public enum Type { INITIAL, INTERMEDIAIRE, FINAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "programme_id", nullable = false)
    private ProgrammeReeducation programme;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;
    @Column(nullable = false)
    private Instant faitLe;
    private Long auteurId;
    @Column(length = 120)
    private String auteurNom;
    /** Échelle visuelle analogique de la douleur, de 0 à 10. */
    private Integer douleur;
    /** Amplitude articulaire mesurée, en degrés. */
    private Integer amplitude;
    /** Force musculaire, cotation MRC de 0 à 5. */
    @Column(name = "force_musculaire")
    private Integer force;
    /** Score d'autonomie de 0 (dépendant) à 100 (autonome), type indice de Barthel. */
    private Integer autonomie;
    /** Périmètre de marche, en mètres. */
    private Integer perimetreMarche;
    @Column(length = 200)
    private String testFonctionnel;
    @Column(length = 1000)
    private String commentaire;

    public BilanReeducation(ProgrammeReeducation programme, Type type, Long auteurId, String auteurNom, Integer douleur, Integer amplitude,
                            Integer force, Integer autonomie, Integer perimetreMarche, String testFonctionnel, String commentaire) {
        this.programme = programme;
        this.type = type;
        this.faitLe = Instant.now();
        this.auteurId = auteurId;
        this.auteurNom = auteurNom;
        this.douleur = douleur;
        this.amplitude = amplitude;
        this.force = force;
        this.autonomie = autonomie;
        this.perimetreMarche = perimetreMarche;
        this.testFonctionnel = testFonctionnel;
        this.commentaire = commentaire;
    }
}
