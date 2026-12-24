package Gestion.Clinique.Samake.Assurance;

import Gestion.Clinique.Samake.Assurance.PriseEnCharge.Source;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Point d'entrée utilisé par la caisse, la pharmacie et l'hospitalisation : part de l'organisme sur un document et
 * verrou des documents déjà présentés à un organisme.
 */
@Component
public class TiersPayant {
    private final PriseEnChargeRepository prises;

    public TiersPayant(PriseEnChargeRepository prises) { this.prises = prises; }

    public long part(Source source, Long id, long total) {
        return prises.duDocument(source, id).map(p -> p.partPour(total)).orElse(0L);
    }

    /** Prises en charge de plusieurs documents du même type, par numéro de document. */
    public Map<Long, PriseEnCharge> parDocument(Source source, Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return prises.findBySourceAndSourceIdIn(source, ids).stream().collect(Collectors.toMap(PriseEnCharge::getSourceId, p -> p));
    }

    public Vue vue(Source source, Long id, long total) {
        return prises.duDocument(source, id).map(p -> new Vue(p, total)).orElse(null);
    }

    public static Vue vue(PriseEnCharge prise, long total) { return prise == null ? null : new Vue(prise, total); }

    /** Un document présenté dans un bordereau ne change plus : son montant a été déclaré à l'organisme. */
    public void verifierModifiable(Source source, Long id) {
        prises.duDocument(source, id).filter(p -> p.getBordereau() != null).ifPresent(p -> {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce document figure sur le bordereau " + p.getBordereau().getNumero() + " : il ne peut plus être modifié.");
        });
    }

    /** Prise en charge affichée sur une facture, une ordonnance ou un séjour. */
    public record Vue(Long id, String organisme, String convention, String numeroAssure, Couverture.Qualite qualite, int taux,
                      Long plafond, String numeroBon, long partAssureur, String bordereau, long montantRejete, LocalDate finDroits) {
        Vue(PriseEnCharge p, long total) {
            this(p.getId(), p.getOrganisme().getNom(), p.getCouverture().getConvention().getNom(), p.getCouverture().getNumeroAssure(),
                    p.getCouverture().getQualite(), p.getTaux(), p.getPlafond(), p.getNumeroBon(), p.partPour(total),
                    p.getBordereau() == null ? null : p.getBordereau().getNumero(), p.getMontantRejete(), p.getCouverture().getFin());
        }
    }
}
