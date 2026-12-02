package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.Paiement;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Repository.AnalyseRepository;
import Gestion.Clinique.Samake.Repository.PaiementRepository;
import Gestion.Clinique.Samake.Repository.ReglementFactureRepository;
import Gestion.Clinique.Samake.Repository.TicketRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;


@Service
public class PaiementService {

    @Autowired
    private PaiementRepository paiementRepository;

    @Autowired
    private TicketRepository ticketRepository;

    @Autowired
    private AnalyseRepository analyseRepository;

    @Autowired
    private ReglementFactureRepository reglementsFacture;



    public double calculerSommeTotalDesPaiements() {
        List<Paiement> paiements = paiementRepository.findByEstPayeTrueAndEstAnnuleFalse();
        return paiements.stream()
                .mapToDouble(Paiement::getMontant) // Récupérer le montant de chaque paiement
                .sum() + reglementsFacture.totalEncaissements();
    }

    @Transactional
    public String annulerPaiement(Long paiementId) {
        Optional<Paiement> paiementOptional = paiementRepository.findForUpdateById(paiementId);

        if (paiementOptional.isPresent()) {
            Paiement paiement = paiementOptional.get();
            if (!paiement.isEstAnnule()) { // Vérifiez si le paiement n'est pas déjà annulé
                paiement.setEstAnnule(true); // Marquez comme annulé

                // Si le paiement est lié à un ticket
                if (paiement.getTicket() != null) {
                    Ticket ticket = ticketRepository.findForUpdateById(paiement.getTicket().getId()).orElseThrow();
                    ticket.setEstPaye(false); // Marquez le ticket comme non payé
                    ticket.setDatePaiement(null);
                }

                // Si le paiement est lié à une analyse
                if (paiement.getAnalyse() != null) {
                    Analyse analyse = analyseRepository.findForUpdateById(paiement.getAnalyse().getId()).orElseThrow();
                    analyse.setEstPaye(false); // Marquez l'analyse comme non payée
                }

                return "Le paiement a été annulé avec succès.";
            } else {
                return "Le paiement a déjà été annulé.";
            }
        } else {
            return "Paiement introuvable.";
        }
    }



}
