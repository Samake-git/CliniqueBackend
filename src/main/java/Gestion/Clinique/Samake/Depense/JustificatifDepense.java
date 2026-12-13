package Gestion.Clinique.Samake.Depense;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Pièce justificative d'une dépense (photo ou PDF de la facture), rangée à part pour ne pas alourdir les listes. */
@Entity
@Table(name = "justificatif_depense")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JustificatifDepense extends StructureEntity {
    @Id
    @Column(name = "depense_id")
    private Long depenseId;
    @Column(nullable = false, length = DepenseService.TAILLE_MAX)
    private byte[] contenu;

    public JustificatifDepense(Long depenseId, byte[] contenu) {
        this.depenseId = depenseId;
        this.contenu = contenu;
    }

    public void remplacer(byte[] contenu) { this.contenu = contenu; }
}
