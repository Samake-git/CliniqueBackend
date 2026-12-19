package Gestion.Clinique.Samake.Rapport;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.HashMap;
import java.util.Map;

/** Identifiants DHIS2 de la structure (unité d'organisation, formulaire) et correspondance des indicateurs. */
@Entity
@Table(name = "parametres_rapport")
@Getter
@Setter
@NoArgsConstructor
public class ParametresRapport extends StructureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** UID de l'unité d'organisation (le CSCom) dans DHIS2. */
    @Column(name = "org_unit", length = 20)
    private String orgUnit;
    /** UID du formulaire (data set) du RMA dans DHIS2. */
    @Column(name = "data_set", length = 20)
    private String dataSet;
    @Column(name = "population_aire")
    private Long populationAire;
    @Column(length = 120)
    private String district;
    /** Code de l'indicateur → « dataElement » ou « dataElement.categoryOptionCombo ». */
    @ElementCollection
    @CollectionTable(name = "parametres_rapport_dhis2", joinColumns = @JoinColumn(name = "parametres_id"))
    @MapKeyColumn(name = "indicateur", length = 60)
    @Column(name = "cible", length = 50)
    private Map<String, String> correspondances = new HashMap<>();
}
