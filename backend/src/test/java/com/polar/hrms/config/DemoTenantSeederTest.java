package com.polar.hrms.config;

import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.platform.service.TenantSubscriptionService;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import com.polar.hrms.tenant.repository.TenantRepository;
import com.polar.hrms.tenant.repository.TenantUserRepository;
import com.polar.hrms.tenant.service.TenantService;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class DemoTenantSeederTest {

    @Test
    void skipsProvisioningWhenDemoPasswordIsMissing() {
        TenantRepository tenantRepository = mock(TenantRepository.class);
        TenantUserRepository tenantUserRepository = mock(TenantUserRepository.class);
        TenantService tenantService = mock(TenantService.class);
        TenantAwareTransactionCallback transactionCallback =
                mock(TenantAwareTransactionCallback.class);
        EmployeeRepository employeeRepository = mock(EmployeeRepository.class);
        DemoTenantBaselineProvisioner baselineProvisioner =
                mock(DemoTenantBaselineProvisioner.class);
        TenantSubscriptionService tenantSubscriptionService =
                mock(TenantSubscriptionService.class);

        DemoTenantSeeder seeder = new DemoTenantSeeder(
                tenantRepository,
                tenantUserRepository,
                tenantService,
                transactionCallback,
                employeeRepository,
                baselineProvisioner,
                tenantSubscriptionService,
                "");

        seeder.run(null);

        verifyNoInteractions(tenantRepository, tenantUserRepository, tenantService,
                transactionCallback, employeeRepository, baselineProvisioner,
                tenantSubscriptionService);
    }
}
