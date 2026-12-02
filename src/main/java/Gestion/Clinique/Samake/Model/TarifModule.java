package Gestion.Clinique.Samake.Model;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Column;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class TarifModule {
    @Id
    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private ModuleStructure module;

    @Column(nullable = false)
    private long montantMensuel;
}
