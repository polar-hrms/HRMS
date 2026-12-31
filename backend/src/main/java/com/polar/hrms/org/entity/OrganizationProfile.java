package com.polar.hrms.org.entity;

import com.polar.hrms.common.persistence.BaseTenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "org_organization_profiles", schema = "polar_org")
public class OrganizationProfile extends BaseTenantEntity {

    @Id
    @Column(name = "organization_profile_id", nullable = false, updatable = false)
    private UUID organizationProfileId;

    @Column(name = "legal_name", length = 200)
    private String legalName;

    @Column(name = "logo_url", length = 500)
    private String logoUrl;

    @Column(name = "website", length = 200)
    private String website;

    @Column(name = "business_email", length = 255)
    private String businessEmail;

    @Column(name = "contact_number", length = 30)
    private String contactNumber;

    @Column(name = "address_line1", length = 200)
    private String addressLine1;

    @Column(name = "address_line2", length = 200)
    private String addressLine2;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "pin_code", length = 10)
    private String pinCode;

    @Column(name = "country", nullable = false, length = 2)
    private String country;

    @Column(name = "country_id")
    private UUID countryId;

    @Column(name = "state_id")
    private UUID stateId;

    @Column(name = "city_id")
    private UUID cityId;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "timezone", nullable = false, length = 50)
    private String timezone;

    @Column(name = "date_format", nullable = false, length = 20)
    private String dateFormat;

    @Column(name = "week_start", nullable = false)
    private short weekStart;

    @Column(name = "financial_year_start_month", nullable = false)
    private short financialYearStartMonth;

    @Column(name = "default_working_days", nullable = false)
    private short defaultWorkingDays;

    @Column(name = "employee_code_prefix", nullable = false, length = 10)
    private String employeeCodePrefix;

    @Column(name = "employee_code_next_number", nullable = false)
    private long employeeCodeNextNumber;

    protected OrganizationProfile() {
    }

    /**
     * Platform defaults inherited from {@code sys_app_settings} when a tenant is
     * provisioned (Phase 11). Existing tenants keep their stored values.
     */
    public record Defaults(
            String country,
            String timezone,
            String dateFormat,
            String currency,
            short weekStart,
            short financialYearStartMonth,
            short defaultWorkingDays) {

        public static Defaults legacy() {
            return new Defaults("IN", "Asia/Kolkata", "DD-MM-YYYY", "INR", (short) 1, (short) 4, (short) 5);
        }
    }

    public OrganizationProfile(UUID tenantId, String legalName, UUID actorId) {
        this(tenantId, legalName, actorId, Defaults.legacy());
    }

    public OrganizationProfile(UUID tenantId, String legalName, UUID actorId, Defaults defaults) {
        this.organizationProfileId = UUID.randomUUID();
        initializeCommon(tenantId, actorId);
        this.legalName = legalName;
        this.country = defaults.country();
        this.currency = defaults.currency();
        this.timezone = defaults.timezone();
        this.dateFormat = defaults.dateFormat();
        this.weekStart = defaults.weekStart();
        this.financialYearStartMonth = defaults.financialYearStartMonth();
        this.defaultWorkingDays = defaults.defaultWorkingDays();
        this.employeeCodePrefix = "VRE";
        this.employeeCodeNextNumber = 1;
    }

    /**
     * Copies the contact details captured during public tenant registration.
     * Legal name and platform defaults are already set by the constructor.
     */
    public void applyRegistrationContact(
            String businessEmail, String contactNumber, UUID actorId) {
        this.businessEmail = businessEmail;
        this.contactNumber = contactNumber;
        touch(actorId);
    }

    public void update(
            String legalName,
            String logoUrl,
            String website,
            String businessEmail,
            String contactNumber,
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String pinCode,
            String country,
            UUID countryId,
            UUID stateId,
            UUID cityId,
            String currency,
            String timezone,
            String dateFormat,
            short weekStart,
            short financialYearStartMonth,
            short defaultWorkingDays,
            String employeeCodePrefix,
            UUID actorId) {
        this.legalName = legalName;
        this.logoUrl = logoUrl;
        this.website = website;
        this.businessEmail = businessEmail;
        this.contactNumber = contactNumber;
        this.addressLine1 = addressLine1;
        this.addressLine2 = addressLine2;
        this.city = city;
        this.state = state;
        this.pinCode = pinCode;
        this.country = country;
        this.countryId = countryId;
        this.stateId = stateId;
        this.cityId = cityId;
        this.currency = currency;
        this.timezone = timezone;
        this.dateFormat = dateFormat;
        this.weekStart = weekStart;
        this.financialYearStartMonth = financialYearStartMonth;
        this.defaultWorkingDays = defaultWorkingDays;
        this.employeeCodePrefix = employeeCodePrefix;
        touch(actorId);
    }

    public void updateLogoUrl(String logoUrl, UUID actorId) {
        this.logoUrl = logoUrl;
        touch(actorId);
    }

    /**
     * Reserves the next employee-code sequence value. The caller must hold a
     * row lock on this profile (SELECT ... FOR UPDATE) so concurrent employee
     * creation cannot read the same value.
     */
    public long takeNextEmployeeCodeNumber(UUID actorId) {
        long reserved = this.employeeCodeNextNumber;
        this.employeeCodeNextNumber = reserved + 1;
        touch(actorId);
        return reserved;
    }

    public UUID getOrganizationProfileId() {
        return organizationProfileId;
    }

    public String getLegalName() {
        return legalName;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public String getWebsite() {
        return website;
    }

    public String getBusinessEmail() {
        return businessEmail;
    }

    public String getContactNumber() {
        return contactNumber;
    }

    public String getAddressLine1() {
        return addressLine1;
    }

    public String getAddressLine2() {
        return addressLine2;
    }

    public String getCity() {
        return city;
    }

    public String getState() {
        return state;
    }

    public String getPinCode() {
        return pinCode;
    }

    public String getCountry() {
        return country;
    }

    public UUID getCountryId() {
        return countryId;
    }

    public UUID getStateId() {
        return stateId;
    }

    public UUID getCityId() {
        return cityId;
    }

    public String getCurrency() {
        return currency;
    }

    public String getTimezone() {
        return timezone;
    }

    public String getDateFormat() {
        return dateFormat;
    }

    public short getWeekStart() {
        return weekStart;
    }

    public short getFinancialYearStartMonth() {
        return financialYearStartMonth;
    }

    public short getDefaultWorkingDays() {
        return defaultWorkingDays;
    }

    public String getEmployeeCodePrefix() {
        return employeeCodePrefix;
    }

    public long getEmployeeCodeNextNumber() {
        return employeeCodeNextNumber;
    }
}
