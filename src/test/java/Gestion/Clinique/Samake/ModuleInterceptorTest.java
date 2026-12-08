package Gestion.Clinique.Samake;

import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.StructureAccess;
import Gestion.Clinique.Samake.config.Acces;
import Gestion.Clinique.Samake.config.ModuleInterceptor;
import Gestion.Clinique.Samake.config.ModuleRequis;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModuleInterceptorTest {
    private final StructureAccess access = mock(StructureAccess.class);
    private final ModuleInterceptor interceptor = new ModuleInterceptor(access);
    private final Structure structure = new Structure();

    public static class NonDeclare { public void action() {} }

    @ModuleRequis(ModuleStructure.LABORATOIRE)
    public static class Laboratoire {
        public void lire() {}
        @ModuleRequis({ModuleStructure.LABORATOIRE, ModuleStructure.ACCUEIL}) public void encaisser() {}
        @Acces(Acces.Perimetre.STRUCTURE) public void abonnement() {}
    }

    @BeforeEach
    void connecter() {
        SecurityContextHolder.getContext().setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(new Utilisateur(), null, List.of()));
        structure.setModules(Set.of(ModuleStructure.LABORATOIRE));
        when(access.current()).thenReturn(structure);
    }

    @AfterEach
    void deconnecter() { SecurityContextHolder.clearContext(); }

    private int statut(Object bean, String methode) throws Exception {
        var response = new MockHttpServletResponse();
        boolean ok = interceptor.preHandle(new MockHttpServletRequest(), response,
            new HandlerMethod(bean, bean.getClass().getMethod(methode)));
        return ok ? 200 : response.getStatus();
    }

    @Test
    void routeNonDeclareeEstRefusee() throws Exception {
        assertEquals(403, statut(new NonDeclare(), "action"));
    }

    @Test
    void leModuleDeclareSurLaClasseEtLaMethodeEstApplique() throws Exception {
        assertEquals(200, statut(new Laboratoire(), "lire"));
        assertEquals(403, statut(new Laboratoire(), "encaisser"));
        structure.setModules(Set.of(ModuleStructure.LABORATOIRE, ModuleStructure.ACCUEIL));
        assertEquals(200, statut(new Laboratoire(), "encaisser"));
    }

    @Test
    void abonnementExpireBloqueLesModulesMaisPasLaGestionDeLAbonnement() throws Exception {
        structure.setAbonnementJusquau(LocalDate.now().minusDays(2));
        assertEquals(403, statut(new Laboratoire(), "lire"));
        assertEquals(200, statut(new Laboratoire(), "abonnement"));
    }
}
