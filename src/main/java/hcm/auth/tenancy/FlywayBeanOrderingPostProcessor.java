package hcm.auth.tenancy;

import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.BeansException;
import org.springframework.stereotype.Component;

/**
 * Forces the auto-configured {@code entityManagerFactory} bean to depend on
 * {@link PlatformFlywayInitializer}, guaranteeing platform migrations run
 * BEFORE Hibernate validates the schema (per ADR-0002).
 *
 * <p>Without this, {@code @PostConstruct} on PlatformFlywayInitializer gives no
 * ordering guarantee relative to entityManagerFactory — Spring Data JPA repository
 * proxies force early EMF creation, which can happen before migrations run,
 * causing SchemaManagementException on any newly-added table.</p>
 */
@Component
public class FlywayBeanOrderingPostProcessor implements BeanFactoryPostProcessor {

    private static final String EMF_BEAN_NAME = "entityManagerFactory";
    private static final String PLATFORM_INITIALIZER_BEAN = "platformFlywayInitializer";

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        if (beanFactory.containsBeanDefinition(EMF_BEAN_NAME)) {
            BeanDefinition emfDefinition = beanFactory.getBeanDefinition(EMF_BEAN_NAME);
            emfDefinition.setDependsOn(
                append(emfDefinition.getDependsOn(), PLATFORM_INITIALIZER_BEAN)
            );
        }
    }

    private String[] append(String[] existing, String toAdd) {
        if (existing == null) {
            return new String[]{toAdd};
        }
        String[] result = new String[existing.length + 1];
        System.arraycopy(existing, 0, result, 0, existing.length);
        result[existing.length] = toAdd;
        return result;
    }
}