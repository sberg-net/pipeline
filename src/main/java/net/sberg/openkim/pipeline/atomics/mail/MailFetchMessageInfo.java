package net.sberg.openkim.pipeline.atomics.mail;

import jakarta.mail.*;
import net.sberg.openkim.pipeline.AtomicInputException;
import net.sberg.openkim.pipeline.PipelineOp;
import org.eclipse.angus.mail.pop3.POP3Folder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;

/**
 * Fetches message header information from a POP3 or IMAP folder.
 * A {@code Map<String,Object>} will be used for input / output information transport.
 * @Input   key: {@code MAIL_SESSION}<br>
 *          value: MailSession [{@code jakarta.mail.Session}] (pop3, pop3s, imap or imaps)<br>
 *          key: {@code MAIL_GETMESSAGES_USER}<br>
 *          value: Username [{@code String}]<br>
 *          key: {@code MAIL_GETMESSAGES_PASSWORD}<br>
 *          value: Password [{@code String}]<br>
 *          key: {@code MAIL_GETMESSAGES_FOLDER}<br>
 *          value: MailFolder [{@code String}], optional (default INBOX)<br>
 * @Output  key: {@code MAIL_FETCHMSGINFO}<br>
 *          value: MessageHeadInfoList [{@code List<MessageHeadInfo>}]
 */
public class MailFetchMessageInfo extends MailKeys implements PipelineOp {

    private static final Logger logger = LoggerFactory.getLogger(MailFetchMessageInfo.class);

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Map<String, Object> execute(Map input) throws MessagingException, AtomicInputException {
        if (!(input.get(MAIL_SESSION) instanceof Session session))
            throw new AtomicInputException("MAIL_SESSION must be a Session");
        if (!(input.get(MAIL_GETMESSAGES_USER) instanceof String user))
            throw new AtomicInputException("MAIL_GETMESSAGES_USER must be a String");
        if (!(input.get(MAIL_GETMESSAGES_PASSWORD) instanceof String password))
            throw new AtomicInputException("MAIL_GETMESSAGES_PASSWORD must be a String");

        Object folderInput = input.get(MAIL_GETMESSAGES_FOLDER);
        if (folderInput != null && !(folderInput instanceof String))
            throw new AtomicInputException("MAIL_GETMESSAGES_FOLDER must be a String");

        String protocol = session.getProperties().getProperty("mail.store.protocol", "imap");
        if (!List.of("pop3", "pop3s", "imap", "imaps").contains(protocol))
            throw new AtomicInputException("Expected pop3, pop3s, imap or imaps as mail.store.protocol");
        String folderName = folderInput == null ? "INBOX" : (String) folderInput;

        Store store = null;
        Folder folder = null;
        List<MessageHeadInfo> messageInfoList = new ArrayList<>();
        try {
            store = session.getStore(protocol);
            store.connect(user, password);
            folder = store.getFolder(folderName);
            folder.open(Folder.READ_ONLY);
            if (!(folder instanceof POP3Folder) && !(folder instanceof UIDFolder))
                throw new MessagingException(protocol.toUpperCase() + " folder does not support message UIDs");

            Message[] messages = folder.getMessages();
            FetchProfile profile = new FetchProfile();
            profile.add(FetchProfile.Item.ENVELOPE);
            profile.add(UIDFolder.FetchProfileItem.UID);
            profile.add(FetchProfile.Item.CONTENT_INFO);
            profile.add(FetchProfile.Item.SIZE);
            folder.fetch(messages, profile);

            logger.debug("Fetched {} {} messages", messages.length, protocol);
            for (Message message : messages)
                messageInfoList.add(getMessageHeadInfo(message, folder));
        } finally {
            if (folder != null && folder.isOpen()) {
                try {
                    folder.close(false);
                } catch (MessagingException e) {
                    logger.error("Error closing {} folder", protocol, e);
                }
            }
            if (store != null) {
                try {
                    store.close();
                } catch (MessagingException e) {
                    logger.error("Error closing {} store", protocol, e);
                }
            }
        }

        input.put(MAIL_FETCHMSGINFO, messageInfoList);
        return input;
    }

    private static MessageHeadInfo getMessageHeadInfo(Message message, Folder folder) throws MessagingException {
        Enumeration<Header> headers = message.getAllHeaders();
        List<Header> allHeaders = new ArrayList<>();
        while (headers.hasMoreElements())
            allHeaders.add(headers.nextElement());

        String[] messageIds = message.getHeader("Message-ID");
        MessageHeadInfo info = new MessageHeadInfo();
        info.setSubject(message.getSubject() == null ? "" : message.getSubject());
        info.setSize(message.getSize());
        info.setSendDate(message.getSentDate());
        info.setFrom(addresses(message.getFrom()));
        info.setTo(addresses(message.getRecipients(Message.RecipientType.TO)));
        info.setCc(addresses(message.getRecipients(Message.RecipientType.CC)));
        info.setMsgId(messageIds == null || messageIds.length == 0 ? "" : messageIds[0]);
        info.setUid(getUid(message, folder));
        info.setAllHeader(allHeaders);
        return info;
    }

    private static String getUid(Message message, Folder folder) throws MessagingException {
        if (folder instanceof POP3Folder pop3Folder)
            return pop3Folder.getUID(message);
        if (folder instanceof UIDFolder uidFolder)
            return Long.toString(uidFolder.getUID(message));
        throw new MessagingException("Folder does not support message UIDs");
    }

    private static List<Address> addresses(Address[] addresses) {
        return addresses == null ? new ArrayList<>() : List.of(addresses);
    }
}