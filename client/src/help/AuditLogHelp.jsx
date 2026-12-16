import "./AuditLogHelp.scss";
import React from "react";
import I18n from "../locale/I18n";

//Every event of the audit log per category, in line with the categories the server records (see AuditAction)
const EVENTS = {
    APPLICATION: [
        "APPLICATION_CREATED",
        "APPLICATION_UPDATED",
        "APPLICATION_DELETED",
        "APPLICATION_CONNECTED",
        "APPLICATION_DISCONNECTED",
        "APPLICATION_MEMBER_ADDED",
        "APPLICATION_MEMBER_REMOVED",
        "CONNECTION_CREATED",
        "CONNECTION_UPDATED",
        "CONNECTION_DELETED",
        "CONNECTION_SECRET_RESET",
        "PRODUCTION_REQUESTED",
        "CHANGE_REQUEST_APPLIED",
        "CHANGE_REQUEST_REJECTED",
        "CHANGE_REQUEST_CANCELLED",
        "CHANGE_REQUEST_RESOLVED",
    ],
    ACCESS: [
        "POLICY_CREATED",
        "POLICY_UPDATED",
        "POLICY_DELETED",
        "CONSENT_UPDATED",
        "ASSURANCE_UPDATED",
    ],
    ORGANISATION: [
        "INVITATION_SENT",
        "INVITATION_RESENT",
        "INVITATION_ACCEPTED",
        "INVITATION_DELETED",
        "JOIN_REQUEST_APPROVED",
        "JOIN_REQUEST_DENIED",
        "MEMBER_REMOVED",
        "MEMBER_AUTHORITY_CHANGED",
        "ORGANISATION_UPDATED",
        "ORGANISATION_METADATA_UPDATED",
        "CONTRACT_REQUESTED",
        "CONTRACT_UPDATED",
    ],
    PENDING: [
        "JOIN_REQUEST_CREATED",
        "CHANGE_REQUEST_SUBMITTED",
    ],
};

const t = key => I18n.t(`help.auditLog.${key}`);

//Help content explaining the audit log and listing every event with its category
const AuditLogHelp = () => (
    <div className="audit-log-help">
        <h4>{t("title")}</h4>
        <p>{t("intro")}</p>
        <p>{t("filters")}</p>
        <p>{t("pending")}</p>
        <h4>{t("eventsTitle")}</h4>
        <table>
            <thead>
            <tr>
                <th>{t("table.event")}</th>
                <th>{I18n.t("help.table.description")}</th>
                <th>{t("table.category")}</th>
            </tr>
            </thead>
            <tbody>
            {Object.entries(EVENTS).flatMap(([category, actions]) => actions.map(action => <tr key={action}>
                <td>{I18n.t(`auditLog.events.${action}.title`)}</td>
                <td>{t(`events.${action}`)}</td>
                <td>{I18n.t(`auditLog.categories.${category}`)}</td>
            </tr>))}
            </tbody>
        </table>
    </div>
);

export default AuditLogHelp;
