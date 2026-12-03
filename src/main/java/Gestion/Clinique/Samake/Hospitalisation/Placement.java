package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;
import java.time.Instant;

/** Période passée dans un lit : base du calcul des nuitées, avec le tarif figé au placement. */
@Entity
@Table(name = "placement_hospitalisation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Placement extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sejour_id", nullable = false)
    private Sejour sejour;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lit_id", nullable = false)
    private Lit lit;
    @Column(nullable = false)
    private Instant debut;
    private Instant fin;
    private long tarifNuitee;
    @Column(length = 300)
    private String motif;
    private Long auteur;

    public Placement(Sejour sejour, Lit lit, long tarifNuitee, String motif, Long auteur) {
        this.sejour = sejour;
        this.lit = lit;
        this.tarifNuitee = tarifNuitee;
        this.motif = motif;
        this.auteur = auteur;
        this.debut = Instant.now();
    }

    public void terminer() { this.fin = Instant.now(); }
}
