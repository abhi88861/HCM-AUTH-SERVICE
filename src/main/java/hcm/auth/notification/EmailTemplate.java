package hcm.auth.notification;

/**
 * Registry of HTML email templates under src/main/resources/templates/email/.
 * Each entry maps to a Thymeleaf file and a subject template.
 *
 * Subject lines support Thymeleaf SpEL too — see NotificationService.renderSubject.
 */
public enum EmailTemplate {

    OTP_LOGIN              ("email/otp",                 "Your %s login code"),
    OTP_MFA                ("email/otp",                 "Your %s verification code"),
    OTP_RESET_PASSWORD     ("email/otp",                 "Reset your %s password"),
    OTP_EMAIL_VERIFICATION ("email/otp",                 "Verify your %s email address"),

    WELCOME_TENANT         ("email/welcome-tenant",      "Welcome to %s — your trial is live"),
    TRIAL_EXPIRING         ("email/trial-expiring",      "Your %s trial ends soon"),

    EMPLOYEE_INVITE        ("email/employee-invite",     "You've been invited to %s"),

    OFFER_LETTER           ("email/offer-letter",        "Your offer from %s"),
    ONBOARDING_INVITE      ("email/onboarding-invite",   "Complete your onboarding for %s"),
    JOINING_LETTER         ("email/joining-letter",      "Welcome aboard at %s — joining letter"),

    // Future blocks will add:
    //   PROBATION_REMINDER, RELIEVING_LETTER, EXPERIENCE_LETTER
    ;

    private final String templateFile;
    private final String subjectFormat;   // %s = platform/tenant name

    EmailTemplate(String templateFile, String subjectFormat) {
        this.templateFile  = templateFile;
        this.subjectFormat = subjectFormat;
    }

    public String templateFile()  { return templateFile;  }
    public String subjectFormat() { return subjectFormat; }
}
