package Gestion.Clinique.Samake.Rapport;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Rapport mensuel d'activités (RMA) validé par le responsable : les chiffres sont figés à la validation, pour que ce qui
 * a été transmis au district ne change plus, même si des saisies tardives arrivent ensuite.
 */
@Entity
@Table(name = "rapport_mensuel", uniqueConstraints = @UniqueConstraint(name = "uk_rapport_mensuel_mois", columnNames = {"tenant_id", "mois"}))
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RapportMensuel extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** AAAA-MM. */
    @Column(nullable = false, length = 7)
    private String mois;
    @Lob
    @Column(nullable = false, columnDefinition = "TEXT")
    private String contenu;
    @Column(name = "valide_le", nullable = false)
    private Instant valideLe;
    @Column(name = "valide_par", length = 160)
    private String validePar;
    @Column(length = 1000)
    private String commentaire;
    @Column(name = "transmis_le")
    private Instant transmisLe;
    @Column(name = "transmis_par", length = 160)
    private String transmisPar;

    RapportMensuel(String mois, String contenu, String validePar, String commentaire) {
        this.mois = mois;
        this.contenu = contenu;
        this.valideLe = Instant.now();
        this.validePar = validePar;
        this.commentaire = commentaire;
    }
}
