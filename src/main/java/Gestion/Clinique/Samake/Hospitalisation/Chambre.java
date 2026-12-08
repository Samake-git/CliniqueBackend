package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import Gestion.Clinique.Samake.Model.StructureEntity;

/** Chambre d'un service ; son tarif de nuitée est figé sur chaque placement. */
@Entity
@Table(name = "chambre_hospitalisation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Chambre extends StructureEntity {
    public enum Categorie { COMMUNE, INDIVIDUELLE, VIP, SOINS_INTENSIFS }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unite_id", nullable = false)
    private Unite unite;
    @Column(nullable = false, length = 30)
    private String numero;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Categorie categorie;
    private long tarifNuitee;
    private boolean actif = true;

    public Chambre(Unite unite, String numero, Categorie categorie, long tarifNuitee) {
        this.unite = unite;
        modifier(numero, categorie, tarifNuitee, true);
    }

    public void modifier(String numero, Categorie categorie, long tarifNuitee, boolean actif) {
        this.numero = numero;
        this.categorie = categorie;
        this.tarifNuitee = tarifNuitee;
        this.actif = actif;
    }
}
