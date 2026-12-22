import "./TeamManagement.scss";
import React, {useState} from "react";
import I18n from "../locale/I18n";
import {Entities} from "../components/Entities.jsx";
import {dateFromEpoch} from "../utils/Date.js";
import {UserMembership} from "../components/UserMembership.jsx";
import {allAuthorities, authorities} from "../utils/Permissions.js";
import {useNavigate} from "react-router";
import SelectField from "../components/SelectField.jsx";
import {useAppStore} from "../stores/AppStore.js";

const authorityOptions = [{value: "ALL", label: I18n.t("roles.all")}]
    .concat(allAuthorities.map(authority => ({
        value: authority,
        label: I18n.t(`roles.${authority.toLowerCase()}`)
    })));

export const TeamManagement = ({organization, currentUserAuthority}) => {

    const currentUser = useAppStore(state => state.user);

    const navigate = useNavigate();

    const [authority, setAuthority] = useState(authorityOptions[0].value);

    const renderOrganizationMembers = () => {
        const columns = [
            {
                key: "user__name",
                header: I18n.t("teamManagement.nameEmail"),
                mapper: membership => <UserMembership user={membership.user} currentUser={currentUser}/>
            },
            {
                key: "role",
                header: I18n.t("teamManagement.role"),
                mapper: membership => I18n.t(`roles.${membership.authority.toLowerCase()}`)
            },
            {
                key: "createdAt",
                header: I18n.t("teamManagement.active"),
                mapper: membership => dateFromEpoch(membership.createdAt)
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
                entities={organization.organizationMemberships.filter(m => authority === "ALL" || m.authority === authority)}
                modelName="teamManagement"
                defaultSort="user__name"
                title={I18n.t("teamManagement.maintain", {name: organization.name})}
                columns={columns}
                filters={filters()}
                showNew={currentUserAuthority !== authorities.GUEST}
                displaySearch={true}
                searchAttributes={["user__name", "user__email"]}
                newEntityFunc={() => navigate(`/invitation/${organization.id}`)}
                rowLinkMapper={currentUserAuthority === authorities.ADMIN ?
                    (e, membership) => navigate(`/user/${organization.id}/${membership.id}`) : undefined}
                rowHrefMapper={currentUserAuthority === authorities.ADMIN ?
                    membership => `/user/${organization.id}/${membership.id}` : undefined}
                inputFocus={true}/>
        )
    };

    return (
        <div className="organization-memberships">
            {renderOrganizationMembers()}
        </div>
    )
}
