# Release notes

## 1.0.0

### Features

**Institution administrators**
- Register and manage applications (SAML service providers and OIDC relying parties) for your institution.
- Import existing SAML metadata (URL or XML) to create an application quickly.
- Check entity IDs and application names for uniqueness while you type.
- Connect an application to identity providers in the test environment.
- Request production connections and disconnections through change requests, synced to SURFconext Manage.
- Cancel pending connection and disconnection requests.
- Migrate an existing SURFconext service to SURF Access.
- Manage attribute release (ARP), consent and level of assurance per application.
- Create access policies for applications, including step-up (LoA) policies with negated attributes and CIDR ranges.
- Use SURFconext Invite roles in policies, based on a roles summary of your institution.
- Reset the OIDC client secret of a connection.
- Manage your institution: contract status, contact details and its applications.
- Manage members with the roles Admin, Member and Guest, and give guests access to specific applications only.
- Invite colleagues by email, and resend or cancel invitations.
- Approve or reject join requests from users who want to join your institution.
- See open tasks (change requests and join requests) in one overview.
- View usage and login statistics per application and time frame.
- Browse the audit log to see who changed what and when.
- Open SURFconext Invite and SRAM directly from the menu, and contact the SURF Servicedesk with a feedback button available on every screen.

**Institution members and guests**
- See the applications you have access to on a personal home page, limited to your role and application memberships.
- View application and connection details according to your role; guests only see applications they are a member of.
- Request to join an institution or accept an invitation, and view your profile and memberships.

**External users from commercial organizations (users who sign in with eduID)**
- Create and manage the organization of your commercial company or service provider, as opposed to the read-only institutions that come from SURFconext.
- Register your applications as a service provider and connect them to the identity providers of institutions.
- Request production connections for your applications, including the applicable terms (Fair Use Policy or SURF Connection Agreement).
- Invite colleagues from your company by email and manage their roles as Admin, Member or Guest.
- Give guests access to individual applications only.
- Approve or reject join requests from colleagues who want to join your organization.
- Receive email notifications about invitations, join requests and connection requests.
- Delete your organization and all its applications when you no longer need it.
- Be recognized as an external user in your profile, with a clear explanation of the difference with institutional users.

**SURF operators (super users)**
- Search across all institutions, organizations and applications.
- Impersonate users to reproduce issues and support institutions.
- View the audit log and login statistics across the whole platform.
- Monitor the platform with a system dashboard, including cron jobs and cleanup.
- Review user feedback.
- Review and import identity providers and service providers from SURFconext Manage.
- Seed demo data.

**All users**
- Sign in with SURFconext or eduID, with automatic account and institution provisioning.
- Use the interface in English or Dutch, and receive email notifications in your own language.
- Read the release notes and the privacy statement in the application.
- View public platform statistics without signing in.
