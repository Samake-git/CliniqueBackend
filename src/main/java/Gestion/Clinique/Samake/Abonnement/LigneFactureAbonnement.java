package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LigneFactureAbonnement {
    @Enumerated(EnumType.STRING)
    @Column(length = 40, nullable = false)
    private ModuleStructure module;
    @Column(nullable = false, length = 255)
    private String designation;
    /** Tarif mensuel appliqué au moment de l'émission. */
    private long tarifMensuel;
    @Column(length = 120)
    private String quantite;
    private long montant;
}
