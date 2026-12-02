package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.config.Acces;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Notification serveur à serveur de l'opérateur Mobile Money (ou de l'agrégateur).
 *
 * <p>Contrat : corps JSON {@code {"referenceInterne","statut":"REUSSI|ECHOUE","referenceOperateur","montant","message"}},
 * en-tête {@code X-Keneyaso-Signature} = HMAC-SHA256 hexadécimal du corps brut avec
 * {@code keneyaso.paiement.mobile-money.secret-notification}. Sans secret configuré, toute notification est refusée.
 * Un adaptateur propre à l'opérateur choisi traduira son format vers ce contrat.
 */
@Acces(Acces.Perimetre.PUBLIC)
@RestController
@RequestMapping("/api/paiements/notifications")
public class NotificationPaiementController {
    private final PaiementAbonnementService paiements;
    private final PaiementAbonnementRepository depot;
    private final ObjectMapper json;
    private final byte[] secret;

    public NotificationPaiementController(PaiementAbonnementService paiements, PaiementAbonnementRepository depot,
                                          ObjectMapper json,
                                          @Value("${keneyaso.paiement.mobile-money.secret-notification:}") String secret) {
        this.paiements = paiements;
        this.depot = depot;
        this.json = json;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/mobile-money")
    public ResponseEntity<Void> recevoir(@RequestHeader(value = "X-Keneyaso-Signature", required = false) String signature,
                                         @RequestBody byte[] corps) throws Exception {
        if (secret.length < 32) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        if (signature == null || !MessageDigest.isEqual(signer(corps), signature.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII)))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        JsonNode notification = json.readTree(corps);
        String reference = notification.path("referenceInterne").asText("");
        PaiementAbonnement paiement = depot.findByReferenceInterne(reference)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String statut = notification.path("statut").asText("");
        String referenceOperateur = notification.path("referenceOperateur").asText(null);
        switch (statut) {
            case "REUSSI" -> paiements.confirmer(paiement.getId(), referenceOperateur,
                notification.hasNonNull("montant") ? notification.get("montant").asLong() : null, "notification de l’opérateur");
            case "ECHOUE" -> paiements.echouer(paiement.getId(), notification.path("message").asText(null));
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return ResponseEntity.noContent().build();
    }

    private byte[] signer(byte[] corps) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret, "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(corps)).getBytes(StandardCharsets.US_ASCII);
    }
}
