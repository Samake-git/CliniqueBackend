package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Message vocal d'une consigne de soins, rangé à part : il n'est lu que lorsqu'on l'écoute. */
@Entity
@Table(name = "consigne_soin_audio")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsigneSoinAudio extends StructureEntity {
    @Id
    @Column(name = "consigne_id")
    private Long consigneId;
    @Column(name = "type_contenu", nullable = false, length = 60)
    private String typeContenu;
    @Column(nullable = false, length = ConsignesSoinService.TAILLE_MAX)
    private byte[] contenu;

    ConsigneSoinAudio(Long consigneId, String typeContenu, byte[] contenu) {
        this.consigneId = consigneId;
        this.typeContenu = typeContenu;
        this.contenu = contenu;
    }
}
