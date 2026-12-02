package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.config.Acces;
import Gestion.Clinique.Samake.config.ModuleInterceptor;
import Gestion.Clinique.Samake.config.RegleAcces;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.*;

import static Gestion.Clinique.Samake.Model.ModuleStructure.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Chaque route API doit déclarer explicitement le module payant qu'elle consomme
 * (@ModuleRequis) ou son périmètre (@Acces). Ce test échoue dès qu'une route est ajoutée sans déclaration.
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:routes;MODE=MySQL", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "keneyaso.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "keneyaso.admin.email=", "keneyaso.admin.password="
})
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
class RoutesModulesTest {
    @Autowired RequestMappingHandlerMapping mapping;

    private Map<String, RegleAcces> regles() {
        Map<String, RegleAcces> regles = new TreeMap<>();
        List<String> nonDeclarees = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entree : mapping.getHandlerMethods().entrySet()) {
            HandlerMethod methode = entree.getValue();
            if (ModuleInterceptor.estRouteDuFramework(methode)) continue;
            for (String chemin : entree.getKey().getPatternValues()) {
                for (var verbe : entree.getKey().getMethodsCondition().getMethods()) {
                    String route = verbe + " " + chemin;
                    RegleAcces.de(methode).ifPresentOrElse(regle -> regles.put(route, regle), () ->
                        nonDeclarees.add(route + " (" + methode.getBeanType().getSimpleName() + "#" + methode.getMethod().getName() + ")"));
                }
            }
        }
        assertTrue(nonDeclarees.isEmpty(), "Routes sans @ModuleRequis ni @Acces : " + nonDeclarees);
        return regles;
    }

    @Test
    void toutesLesRoutesDeclarentLeurModule() {
        assertFalse(regles().isEmpty());
    }

    @Test
    void lesPerimetresSensiblesRestentCantonnes() {
        regles().forEach((route, regle) -> {
            String chemin = route.substring(route.indexOf(' ') + 1);
            if (regle.perimetre() == Acces.Perimetre.PUBLIC)
                assertTrue(chemin.startsWith("/api/auth/") || chemin.startsWith("/api/paiements/notifications/"),
                    "Route publique inattendue : " + route);
            if (chemin.startsWith("/api/plateforme/"))
                assertEquals(Acces.Perimetre.PLATEFORME, regle.perimetre(), route);
            if (regle.perimetre() == Acces.Perimetre.PLATEFORME)
                assertTrue(chemin.startsWith("/api/plateforme/"), route);
        });
    }

    @Test
    void reglesAttenduesDesRoutesMetier() {
        Map<String, RegleAcces> regles = regles();
        Map<String, RegleAcces> attendues = Map.ofEntries(
            Map.entry("POST /api/caisse/tickets/{ticketId}/facture/paiements", RegleAcces.modules(ACCUEIL)),
            Map.entry("POST /api/caisse/tickets/{ticketId}/facture/analyses/{analyseId}", RegleAcces.modules(LABORATOIRE, ACCUEIL)),
            Map.entry("POST /api/receptionniste/analyse/payer/{analyseId}", RegleAcces.modules(LABORATOIRE, ACCUEIL)),
            Map.entry("GET /api/laboratoire/demandes", RegleAcces.modules(LABORATOIRE)),
            Map.entry("POST /api/pharmacie/lots", RegleAcces.modules(PHARMACIE)),
            Map.entry("POST /api/medecin/Consultation/ajouter", RegleAcces.modules(CONSULTATIONS)),
            Map.entry("GET /api/medecin/rendezvous/afficherTous", RegleAcces.modules(RENDEZ_VOUS)),
            Map.entry("PUT /api/medecin/ticket/traiter/{id}", RegleAcces.modules(ACCUEIL)),
            Map.entry("POST /api/triage/tickets/{ticketId}", RegleAcces.modules(ACCUEIL)),
            Map.entry("GET /api/tableau-de-bord/caisse", RegleAcces.modules(ACCUEIL)),
            Map.entry("GET /api/patient/Analyses/afficher", RegleAcces.modules(LABORATOIRE)),
            Map.entry("GET /api/admin/utilisateurs/AfficherTous", RegleAcces.perimetre(Acces.Perimetre.ABONNEMENT_ACTIF)),
            Map.entry("GET /api/structure", RegleAcces.perimetre(Acces.Perimetre.STRUCTURE)),
            Map.entry("GET /api/patient/session", RegleAcces.perimetre(Acces.Perimetre.STRUCTURE)),
            Map.entry("POST /api/auth/login", RegleAcces.perimetre(Acces.Perimetre.PUBLIC)),
            Map.entry("GET /api/plateforme/structures", RegleAcces.perimetre(Acces.Perimetre.PLATEFORME))
        );
        attendues.forEach((route, regle) -> assertEquals(regle, regles.get(route), route));
    }

    @Test
    void chaqueModuleEstConsommeParAuMoinsUneRoute() {
        Set<ModuleStructure> utilises = EnumSet.noneOf(ModuleStructure.class);
        regles().values().forEach(regle -> utilises.addAll(regle.modules()));
        assertEquals(EnumSet.allOf(ModuleStructure.class), utilises);
    }
}
