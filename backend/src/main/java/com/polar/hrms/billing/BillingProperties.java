package com.polar.hrms.billing;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Part A billing configuration. Razorpay keys are read from environment
 * variables only (RAZORPAY_KEY_ID, RAZORPAY_KEY_SECRET,
 * RAZORPAY_WEBHOOK_SECRET) and are never logged or returned to the client.
 */
@Component
@ConfigurationProperties(prefix = "app.billing")
public class BillingProperties {

    private String razorpayKeyId = "";
    private String razorpayKeySecret = "";
    private String razorpayWebhookSecret = "";
    private String razorpayApiBase = "https://api.razorpay.com/v1";
    private boolean simulationEnabled = false;
    private String simulatedSecret = "";
    /** Owner-controlled live-key switch. Off by default and never auto-enabled. */
    private boolean liveEnabled = false;
    /** G-11 auto-pay feature flag. Off by default. */
    private boolean autopayEnabled = false;

    public String getRazorpayKeyId() {
        return razorpayKeyId;
    }

    public void setRazorpayKeyId(String razorpayKeyId) {
        this.razorpayKeyId = razorpayKeyId;
    }

    public String getRazorpayKeySecret() {
        return razorpayKeySecret;
    }

    public void setRazorpayKeySecret(String razorpayKeySecret) {
        this.razorpayKeySecret = razorpayKeySecret;
    }

    public String getRazorpayWebhookSecret() {
        return razorpayWebhookSecret;
    }

    public void setRazorpayWebhookSecret(String razorpayWebhookSecret) {
        this.razorpayWebhookSecret = razorpayWebhookSecret;
    }

    public String getRazorpayApiBase() {
        return razorpayApiBase;
    }

    public void setRazorpayApiBase(String razorpayApiBase) {
        this.razorpayApiBase = razorpayApiBase;
    }

    public boolean isSimulationEnabled() {
        return simulationEnabled;
    }

    public void setSimulationEnabled(boolean simulationEnabled) {
        this.simulationEnabled = simulationEnabled;
    }

    public String getSimulatedSecret() {
        return simulatedSecret;
    }

    public void setSimulatedSecret(String simulatedSecret) {
        this.simulatedSecret = simulatedSecret;
    }

    public boolean isLiveEnabled() {
        return liveEnabled;
    }

    public void setLiveEnabled(boolean liveEnabled) {
        this.liveEnabled = liveEnabled;
    }

    public boolean isAutopayEnabled() {
        return autopayEnabled;
    }

    public void setAutopayEnabled(boolean autopayEnabled) {
        this.autopayEnabled = autopayEnabled;
    }

    /** Razorpay test-mode keys only. */
    public boolean testModeConfigured() {
        return razorpayKeyId != null && razorpayKeyId.startsWith("rzp_test_")
                && razorpayKeySecret != null && !razorpayKeySecret.isBlank();
    }

    /** Razorpay live-mode keys, allowed only when the owner switch is on. */
    public boolean liveConfigured() {
        return liveEnabled
                && razorpayKeyId != null && razorpayKeyId.startsWith("rzp_live_")
                && razorpayKeySecret != null && !razorpayKeySecret.isBlank();
    }

    public boolean razorpayConfigured() {
        return testModeConfigured() || liveConfigured();
    }

    public boolean webhookConfigured() {
        return razorpayWebhookSecret != null && !razorpayWebhookSecret.isBlank();
    }
}
