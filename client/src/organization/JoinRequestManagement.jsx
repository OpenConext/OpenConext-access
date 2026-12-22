import "./JoinRequestManagement.scss";
import React, {useState} from "react";
import I18n from "../locale/I18n";
import {Entities} from "../components/Entities.jsx";
import {dateFromEpoch} from "../utils/Date.js";
import {UserMembership} from "../components/UserMembership.jsx";
import {authorities} from "../utils/Permissions.js";
import ConfirmationDialog from "../components/ConfirmationDialog.jsx";
import {approvalJoinRequest} from "../api/index.js";
import {useAppStore} from "../stores/AppStore.js";
import {MoreLessToggle} from "../components/MoreLessToggle.jsx";
import {isEmpty} from "../utils/Utils.js";
import {useShallow} from "zustand/react/shallow";
import {Button} from "@surfnet/curve-react";

export const JoinRequestManagement = ({organization, currentUserAuthority, refreshState}) => {

    const {user: currentUser, setFlash} = useAppStore(useShallow(state => ({
        user: state.user,
        setFlash: state.setFlash
    })));

    const [confirmation, setConfirmation] = useState({});
    //The requests that are being handled, to prevent that a request is submitted twice
    const [processing, setProcessing] = useState([]);

    const doApprove = (joinRequest, approved) => {
        setProcessing(ids => [...ids, joinRequest.id]);
        approvalJoinRequest(joinRequest.id, approved, authorities.GUEST)
            .then(() => {
                setFlash(I18n.t(`joinRequestManagement.flash.${approved ? "approved" : "denied"}`, {name: joinRequest.user.name}));
                refreshState();
            })
            //The error itself is handled in the API
            .catch(() => setProcessing(ids => ids.filter(id => id !== joinRequest.id)));
    }

    const doApproveAll = confirmationRequired => {
        if (confirmationRequired) {
            setConfirmation({
                open: true,
                cancel: () => setConfirmation({open: false}),
                action: () => doApproveAll(false),
                question: I18n.t("joinRequestManagement.approveAllConfirmation"),
                okButton: I18n.t("joinRequestManagement.approveAll")
            });
        } else {
            const promises = organization.joinRequests
                .map(joinRequest => approvalJoinRequest(joinRequest.id, true, authorities.GUEST));
            Promise.all(promises).then(() => {
                setConfirmation({});
                setFlash(I18n.t("joinRequestManagement.flash.approveAll"));
                refreshState();
            })
        }
    }

    const renderButtons = joinRequest => {
        const disabled = processing.includes(joinRequest.id);
        return (
            <div className="join-request-buttons">
                <Button size="sm" disabled={disabled} onClick={() => doApprove(joinRequest, true)}>
                    {I18n.t("joinRequestManagement.approve")}
                </Button>
                <Button size="sm" variant="outline" disabled={disabled} onClick={() => doApprove(joinRequest, false)}>
                    {I18n.t("joinRequestManagement.deny")}
                </Button>
            </div>
        )
    }

    const renderJoinRequest = () => {
        if (isEmpty(organization.joinRequests)) {
            return <p>{I18n.t("joinRequestManagement.zeroState", {name: organization.name})}</p>
        }

        const columns = [
            {
                key: "user__name",
                header: I18n.t("joinRequestManagement.nameEmail"),
                mapper: joinRequest => <UserMembership user={joinRequest.user} currentUser={currentUser}/>
            },
            {
                key: "message",
                header: I18n.t("joinRequestManagement.message"),
                mapper: joinRequest => <MoreLessToggle txt={joinRequest.message}
                                                       moreLabel={I18n.t("forms.moreLabel")}
                                                       lessLabel={I18n.t("forms.lessLabel")}
                                                       cutoffNumber={90}/>
            },
            {
                key: "created",
                header: I18n.t("joinRequestManagement.createdAt"),
                mapper: joinRequest => dateFromEpoch(joinRequest.createdAt)
            },
            {
                key: "buttons",
                header: "",
                nonSortable: true,
                mapper: joinRequest => {
                    if (currentUserAuthority !== authorities.ADMIN) {
                        return null;
                    }
                    return renderButtons(joinRequest);
                }
            }
        ]
        return (
            <Entities
                entities={organization.joinRequests}
                modelName="joinRequestManagement"
                defaultSort="user__name"
                title={I18n.t("joinRequestManagement.maintain", {name: organization.name})}
                columns={columns}
                newEntityFunc={() => doApproveAll(true)}
                showNew={currentUserAuthority === authorities.ADMIN}
                newLabel={I18n.t("joinRequestManagement.approveAll")}
                displaySearch={true}
                searchAttributes={["user__name", "user__email"]}
                inputFocus={true}/>
        )
    };
    const {open, cancel, action, question, okButton} = confirmation;
    return (
        <div className="organization-join-requests">
            {open && <ConfirmationDialog confirm={action}
                                         cancel={cancel}
                                         confirmationHeader={I18n.t("forms.approve")}
                                         confirmationTxt={okButton}
                                         question={question}
            />}
            {renderJoinRequest()}
        </div>
    )
}
