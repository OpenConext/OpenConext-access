import "./OpenTasks.scss";
import React from "react";
import {Link} from "react-router";
import {Badge, Item, ItemActions, ItemContent, ItemDescription, ItemMedia, ItemTitle} from "@surfnet/curve-react";
import {ArrowRightIcon} from "@phosphor-icons/react";
import I18n from "../locale/I18n";
import {ItemCard} from "../components/ItemCard.jsx";

//The items that wait for an action of an institution admin, not bound to a period
const OpenTasks = ({tasks, organizationId}) => {

    const destination = task => {
        switch (task.type) {
            case "JOIN_REQUEST":
                return `/users/${organizationId}/joins`;
            case "CHANGE_REQUEST":
                return task.applicationId ? `/connection/${task.applicationId}` : null;
            default:
                return null;
        }
    };

    const params = task => ({
        name: task.name || I18n.t("auditLog.system"),
        target: task.targetName || "",
        organization: task.organizationName || ""
    });

    return (
        <section className="open-tasks">
            <div className="open-tasks-header">
                <h2>{I18n.t("userHome.openTasks.title")}</h2>
                <Badge className="tasks-count">{tasks.length}</Badge>
            </div>
            <ItemCard>
                {tasks.map((task, index) => {
                    const path = destination(task);
                    const content = (
                        <>
                            <ItemMedia>
                                <span className="task-marker" aria-hidden="true"/>
                            </ItemMedia>
                            <ItemContent>
                                <ItemTitle>{I18n.t(`userHome.openTasks.${task.type}.title`, params(task))}</ItemTitle>
                                <ItemDescription>{I18n.t(`userHome.openTasks.${task.type}.description`, params(task))}</ItemDescription>
                            </ItemContent>
                            {path && <ItemActions className="task-action">
                                {I18n.t(`userHome.openTasks.${task.type}.action`)}
                                <ArrowRightIcon/>
                            </ItemActions>}
                        </>
                    );
                    //The whole item is the link, the action only shows where it leads to
                    return (
                        <Item className={path ? "task clickable" : "task"}
                              key={`${task.type}_${task.id || index}`}
                              render={path ? <Link to={path}>{content}</Link> : <div>{content}</div>}/>
                    );
                })}
            </ItemCard>
        </section>
    );
};

export default OpenTasks;
