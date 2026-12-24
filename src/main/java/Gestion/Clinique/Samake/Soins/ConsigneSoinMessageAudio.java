package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Model.StructureEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Son d'une réponse vocale, rangé à part : il n'est lu que lorsqu'on l'écoute. */
@Entity
@Table(name = "consigne_soin_message_audio")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ConsigneSoinMessageAudio extends StructureEntity {
    @Id
    @Column(name = "message_id")
    private Long messageId;
    @Column(name = "type_contenu", nullable = false, length = 60)
    private String typeContenu;
    @Column(nullable = false, length = ConsignesSoinService.TAILLE_MAX)
    private byte[] contenu;

    ConsigneSoinMessageAudio(Long messageId, String typeContenu, byte[] contenu) {
        this.messageId = messageId;
        this.typeContenu = typeContenu;
        this.contenu = contenu;
    }
}
