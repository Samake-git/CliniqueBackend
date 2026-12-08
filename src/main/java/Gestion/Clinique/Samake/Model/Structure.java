package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@com.fasterxml.jackson.annotation.JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
public class Structure {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    private Long version;
    private boolean active = true;
    private java.time.LocalDate abonnementJusquau;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "structure_module", joinColumns = @JoinColumn(name = "structure_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "module", nullable = false)
    private java.util.Set<ModuleStructure> modules = new java.util.HashSet<>();

    public boolean moduleActif(ModuleStructure module) {
        return active && (abonnementJusquau == null || !abonnementJusquau.isBefore(java.time.LocalDate.now(java.time.ZoneOffset.UTC)))
                && (module == null ? !modules.isEmpty() : modules.contains(module));
    }
    @Column(nullable = false, length = 180)
    private String nom;
    private String typeStructure;
    private String logo;
    private String cachet;
    private String adresse;
    private String telephone;
    private String email;
    private String agrement;
    @Column(nullable = false, length = 3)
    private String devise = "XOF";
    @Column(nullable = false)
    private String fuseauHoraire = "Africa/Bamako";
    @Column(length = 1000)
    private String piedDePage;
}
