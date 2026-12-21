package Gestion.Clinique.Samake.config;

import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Configuration;
import java.util.Map;

@Configuration
public class TenantConfiguration implements HibernatePropertiesCustomizer, CurrentTenantIdentifierResolver<Long> {
    public Long resolveCurrentTenantIdentifier() { return StructureContext.idOrUnassigned(); }
    public boolean validateExistingCurrentSessions() { return true; }
    public void customize(Map<String, Object> properties) {
        properties.put("hibernate.tenant_identifier_resolver", this);
    }
}
