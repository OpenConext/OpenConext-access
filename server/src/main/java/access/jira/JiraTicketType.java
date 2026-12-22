package access.jira;

import lombok.AllArgsConstructor;
import lombok.Getter;

//The purpose of a ticket, on which the automations in Jira depend
@Getter
@AllArgsConstructor
public enum JiraTicketType {

    ACTIVATION_REQUEST("SAD ActivationRequest"),
    DEACTIVATION_REQUEST("SAD DeactivationRequest"),
    CHANGE_REQUEST("SAD ChangeRequest"),
    PRODUCTION_REQUEST("SAD ProductionRequest");

    private final String value;

}
