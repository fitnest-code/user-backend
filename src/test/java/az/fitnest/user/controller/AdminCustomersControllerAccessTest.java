package az.fitnest.user.controller;

import az.fitnest.user.configuration.SecurityConfig;
import az.fitnest.user.exception.GlobalExceptionHandler;
import az.fitnest.user.security.FitnestSecurityFilter;
import az.fitnest.user.service.admin.AdminCustomerListService;
import az.fitnest.user.service.dashboard.AdminCustomersSummaryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mockito;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real SecurityConfig + FitnestSecurityFilter: roles come from the gateway's X-User-Id / X-Scopes headers. */
@SpringJUnitWebConfig(AdminCustomersControllerAccessTest.Config.class)
class AdminCustomersControllerAccessTest {

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, FitnestSecurityFilter.class, GlobalExceptionHandler.class, AdminCustomersController.class})
    static class Config {
        @Bean AdminCustomerListService listService() { return Mockito.mock(AdminCustomerListService.class); }
        @Bean AdminCustomersSummaryService summaryService() { return Mockito.mock(AdminCustomersSummaryService.class); }
        @Bean MessageSource messageSource() { return new ResourceBundleMessageSource(); }
    }

    @Autowired WebApplicationContext ctx;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
    }

    @Test
    void adminIsAllowedOnListAndSummary() throws Exception {
        for (String path : new String[]{"/admin/v1/customers", "/admin/v1/customers/summary"}) {
            mvc.perform(get(path).header("X-User-Id", "1").header("X-Scopes", "ROLE_ADMIN")).andExpect(status().isOk());
        }
    }

    @Test
    void nonAdminRolesAreForbidden() throws Exception {
        for (String role : new String[]{"ROLE_GYM_ADMIN", "ROLE_PARTNER", "ROLE_USER"}) {
            for (String path : new String[]{"/admin/v1/customers", "/admin/v1/customers/summary"}) {
                mvc.perform(get(path).header("X-User-Id", "2").header("X-Scopes", role)).andExpect(status().isForbidden());
            }
        }
    }
}
