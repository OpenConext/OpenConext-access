import "./InvitationManagement.scss";
import React, {useState} from "react";
import I18n from "../locale/I18n";
import {Entities} from "../components/Entities.jsx";
import {dateFromEpoch} from "../utils/Date.js";
import {UserMembership} from "../components/UserMembership.jsx";
import {allAuthorities, authorities} from "../utils/Permissions.js";
import ConfirmationDialog from "../components/ConfirmationDialog.jsx";
import {deleteAllInvitations, deleteInvitation, resendInvitation} from "../api/index.js";
import SelectField from "../components/SelectField.jsx";
import {useAppStore} from "../stores/AppStore.js";
import {isEmpty} from "../utils/Utils.js";
import {useShallow} from "zustand/react/shallow";
import {Button} from "@surfnet/curve-react";

const authorityOptions = [{value: "ALL", label: I18n.t("roles.all")}]
    .concat(allAuthorities.map(authority => ({
        value: authority,
        label: I18n.t(`roles.${authority.toLowerCase()}`)
    })));

export const InvitationManagement = ({organization, currentUserAuthority, refreshState}) => {

    const {user: currentUser, setFlash} = useAppStore(useShallow(state => ({
        user: state.user,
        setFlash: state.setFlash
    })));

    const [confirmation, setConfirmation] = useState({});
    const [authority, setAuthority] = useState(authorityOptions[0].value);

    const doDelete = (invitation, confirmationRequired) => {
        if (confirmationRequired) {
            setConfirmation({
                open: true,
                cancel: () => setConfirmation({open: false}),
                action: () => doDelete(invitation, false),
                question: I18n.t("invitationsManagement.deleteConfirmation", {email: invitation.email}),
                okButton: I18n.t("invitationsManagement.revoke")
            });
        } else {
            deleteInvitation(invitation).then(() => {
                setConfirmation({});
                setFlash(I18n.t("invitationsManagement.flashDelete"));
                refreshState();
            })
        }
    }

    const doDeleteAll = (confirmationRequired) => {
        if (confirmationRequired) {
            setConfirmation({
                open: true,
                cancel: () => setConfirmation({open: false}),
                action: () => doDeleteAll(false),
                question: I18n.t("invitationsManagement.deleteAllConfirmation", {name: organization.name}),
                okButton: I18n.t("forms.delete")
            });
        } else {
            deleteAllInvitations(organization).then(() => {
                setConfirmation({});
                setFlash(I18n.t("invitationsManagement.flashDeleteAll"));
                refreshState();
            })
        }
    }

    const doResend = (invitation, confirmationRequired) => {
        if (confirmationRequired) {
            setConfirmation({
                open: true,
                cancel: () => setConfirmation({open: false}),
                action: () => doResend(invitation, false),
                header: I18n.t("invitationsManagement.resend"),
                question: I18n.t("invitationsManagement.resendConfirmation", {email: invitation.email}),
                okButton: I18n.t("invitationsManagement.resend")
            });
        } else {
            resendInvitation(invitation).then(() => {
                setConfirmation({});
                setFlash(I18n.t("invitationsManagement.flashReminderSent"));
                refreshState();
            })
        }
    }

    const renderButtons = invitation => {
        return (
            <div className="invitation-buttons">
                <Button size="sm" variant="outline" onClick={() => doResend(invitation, true)}>
                    {I18n.t("invitationsManagement.resend")}
                </Button>
                <Button size="sm" variant="outline" onClick={() => doDelete(invitation, true)}>
                    {I18n.t("invitationsManagement.revoke")}
                </Button>
            </div>
        )
    }

    const renderOrganizationInvitations = () => {
        if (isEmpty(organization.invitations)) {
            return <p>{I18n.t("invitationsManagement.zeroState", {name: organization.name})}</p>
        }

        const columns = [
            {
                key: "email",
                header: I18n.t("invitationsManagement.email"),
                mapper: invitation => invitation.email
            },
            {
                key: "role",
                header: I18n.t("invitationsManagement.role"),
                mapper: invitation => I18n.t(`roles.${invitation.intendedAuthority.toLowerCase()}`)
            },
            {
                key: "inviter__name",
                header: I18n.t("invitationsManagement.inviter"),
                mapper: invitation => <UserMembership user={invitation.inviter} currentUser={currentUser}/>
            },
            {
                key: "createdAt",
                header: I18n.t("invitationsManagement.createdAt"),
                mapper: invitation => dateFromEpoch(invitation.createdAt)
            },
            {
                key: "expiryDate",
                header: I18n.t("invitationsManagement.expiryDate"),
                mapper: invitation => dateFromEpoch(invitation.expiryDate)
            },
            {
                key: "buttons",
                header: "",
                nonSortable: true,
                mapper: invitation => {
                    if (currentUserAuthority !== authorities.ADMIN ||
                        invitation.intendedAuthority === authorities.ADMIN) {
                        return null;
                    }
                    return renderButtons(invitation);
                }
            }
        ]

        const filters = () => {
            return (
                <SelectField
                    value={authorityOptions.find(option => option.value === authority)
                        || authorityOptions[0]}
                    options={authorityOptions}
                    searchable={false}
                    onChange={option => setAuthority(option.value)}
                    clearable={false}
                />
            )
        }

        return (
            <Entities
                entities={organization.invitations
                    .filter(invitation => invitation.status !== "ACCEPTED")
                    .filter(invitation => authority === "ALL" || invitation.intendedAuthority === authority)}
                modelName="invitationsManagement"
                defaultSort="email"
                title={I18n.t("invitationsManagement.maintain", {name: organization.name})}
                columns={columns}
                filters={filters()}
                showNew={currentUserAuthority === authorities.ADMIN || currentUserAuthority === authorities.SUPER_USER}
                newLabel={I18n.t("invitationsManagement.deleteAll")}
                displaySearch={true}
                searchAttributes={["user__name", "user__email"]}
                newEntityFunc={() => doDeleteAll(true)}
                inputFocus={true}/>
        )
    };

    const {open, cancel, action, question, okButton, header} = confirmation;
    return (
        <div className="organization-invitations">
            {open && <ConfirmationDialog confirm={action}
                                         cancel={cancel}
                                         confirmationHeader={header || I18n.t("forms.delete")}
                                         confirmationTxt={okButton}
                                         question={question}
            />}
            {renderOrganizationInvitations()}

        </div>
    )
}
