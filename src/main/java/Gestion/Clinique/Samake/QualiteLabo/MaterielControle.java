package Gestion.Clinique.Samake.QualiteLabo;

import Gestion.Clinique.Samake.Model.StructureEntity;
import Gestion.Clinique.Samake.Model.TypeAnalyse;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Matériel de contrôle interne de qualité : un lot et un niveau, passé sur un appareil pour un paramètre,
 * avec la valeur cible et l’écart-type qui servent aux règles de Westgard.
 */
@Getter
@Setter
@Entity
@Table(name = "materiel_controle")
public class MaterielControle extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appareil_id", nullable = false)
    private Appareil appareil;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "type_analyse_id", nullable = false)
    private TypeAnalyse typeAnalyse;
    @Column(nullable = false, length = 100)
    private String parametre;
    @Column(length = 30)
    private String codeParametre;
    @Column(length = 30)
    private String unite;
    @Column(nullable = false, length = 40)
    private String niveau;
    @Column(nullable = false, length = 40)
    private String lot;
    @Column(length = 80)
    private String fabricant;
    private LocalDate peremption;
    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal cible;
    @Column(nullable = false, precision = 14, scale = 4)
    private BigDecimal ecartType;
    private boolean actif = true;
}
