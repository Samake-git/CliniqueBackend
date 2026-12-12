package Gestion.Clinique.Samake.Caisse;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Tarif d'un acte de service, fixé par la structure. */
@Entity
@Table(name = "tarif_acte", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "acte"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TarifActe extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ActeTarife acte;
    private long montant;
    private Instant modifieLe;
    private Long modifiePar;

    public TarifActe(ActeTarife acte) {
        this.acte = acte;
    }

    public void fixer(long montant, Long auteur) {
        this.montant = montant;
        this.modifieLe = Instant.now();
        this.modifiePar = auteur;
    }
}
