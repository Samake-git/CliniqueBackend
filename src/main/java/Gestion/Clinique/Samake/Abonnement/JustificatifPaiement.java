package Gestion.Clinique.Samake.Abonnement;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Fichier joint à une déclaration de paiement, rangé à part : les listes de déclarations ne chargent jamais
 * le contenu (jusqu'à 5 Mo chacun), seul le téléchargement du justificatif le lit.
 */
@Entity
@Table(name = "justificatif_paiement")
@Getter
@Setter
@NoArgsConstructor
public class JustificatifPaiement {
    @Id
    @Column(name = "declaration_id")
    private Long declarationId;
    @Column(nullable = false, length = DeclarationPaiementService.TAILLE_MAX)
    private byte[] contenu;

    public JustificatifPaiement(Long declarationId, byte[] contenu) {
        this.declarationId = declarationId;
        this.contenu = contenu;
    }
}
