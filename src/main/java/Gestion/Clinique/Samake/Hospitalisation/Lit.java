package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;

/** Lit d'une chambre. Son état est tenu à jour sous verrou à chaque admission, transfert ou sortie. */
@Entity
@Table(name = "lit_hospitalisation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Lit extends StructureEntity {
    public enum Etat { LIBRE, OCCUPE, NETTOYAGE, HORS_SERVICE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "chambre_id", nullable = false)
    private Chambre chambre;
    @Column(nullable = false, length = 20)
    private String numero;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Etat etat = Etat.LIBRE;

    public Lit(Chambre chambre, String numero) {
        this.chambre = chambre;
        this.numero = numero;
    }

    public void renommer(String numero) { this.numero = numero; }

    public void passer(Etat etat) { this.etat = etat; }
}
