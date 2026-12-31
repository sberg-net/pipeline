package net.sberg.openkim.pipeline.atomics.mail;

import jakarta.mail.*;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import net.sberg.openkim.pipeline.AtomicInputException;
import net.sberg.openkim.pipeline.PipelineOp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Atomic MailImapGetMessages from Session.
 * A {@code Map<String,Object>} will be used for input / output information transport.
 * @Input   key: {@code MAIL_SESSION}<br>
 *          value: MailSession [{@code jakarta.mail.Session}] (imap or imaps, default imap)<br>
 *          key: {@code MAIL_GETMESSAGES_USER}<br>
 *          value: Username [{@code String}] <br>
 *          key: {@code MAIL_GETMESSAGES_PASSWORD}<br>
 *          value: Password [{@code String}] <br>
 *          key: {@code MAIL_GETMESSAGES_FOLDER}<br>
 *          value: MailFolder [{@code String}]<br>
 *          optional: default -> INBOX<br>
 *          key: {@code MAIL_GETMESSAGES_FOLDERMODE}<br>
 *          value: ModeToOpenMailFolder [{@code int}]<br>
 *          optional: default -> Folder.READ_ONLY<br>
 *          key: {@code MAIL_GETMESSAGES_EXPUNGE}<br>
 *          value: expungeDeletedMessagesOnClose [{@code boolean}]<br>
 *          optional: default -> false (true requires Folder.READ_WRITE and expunges all deleted messages in the folder)<br>
 *          key: {@code MAIL_GETMESSAGES_FLAGS}<br>
 *          value: MessageFlagsToBeSet [{@code List<Flags.Flag>}]<br>
 *          optional: default -> emptyList (setting flags requires Folder.READ_WRITE)<br>
 *          key: {@code MAIL_GETMESSAGES_IMAPIDS}<br>
 *          value: GetMessagesByImapUIDList [{@code List<Long>}]<br>
 *          optional: default -> emptyList (means get all messages)
 * @Output  key: {@code MAIL_GETMESSAGES}<br>
 *          value: MimeMessages [{@code List<jakarta.mail.internet.MimeMessage>}]
 */
@Slf4j
public class MailImapGetMessages extends MailKeys implements PipelineOp {

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public Map<String, Object> execute(Map input) throws MessagingException, AtomicInputException {
        if (!(input.get(MAIL_SESSION) instanceof Session session))
            throw new AtomicInputException("MAIL_SESSION must be a Session");
        if (!(input.get(MAIL_GETMESSAGES_USER) instanceof String user))
            throw new AtomicInputException("MAIL_GETMESSAGES_USER must be a String");
        if (!(input.get(MAIL_GETMESSAGES_PASSWORD) instanceof String password))
            throw new AtomicInputException("MAIL_GETMESSAGES_PASSWORD must be a String");

        String protocol = session.getProperties().getProperty("mail.store.protocol", "imap");
        if (!"imap".equals(protocol) && !"imaps".equals(protocol))
            throw new AtomicInputException("Expected imap or imaps as mail.store.protocol");

        String name = (String) input.getOrDefault(MAIL_GETMESSAGES_FOLDER, "INBOX");
        int mode = (int) input.getOrDefault(MAIL_GETMESSAGES_FOLDERMODE, Folder.READ_ONLY);
        boolean expunge = (boolean) input.getOrDefault(MAIL_GETMESSAGES_EXPUNGE, false);
        List<Flags.Flag> flags = (List<Flags.Flag>) input.getOrDefault(MAIL_GETMESSAGES_FLAGS, List.of());
        List<Long> ids = (List<Long>) input.getOrDefault(MAIL_GETMESSAGES_IMAPIDS, List.of());
        if (mode != Folder.READ_WRITE && (expunge || !flags.isEmpty()))
            throw new AtomicInputException("Setting flags or expunging requires Folder.READ_WRITE");

        List<MimeMessage> result = new ArrayList<>();
        try (Store store = session.getStore(protocol)) {
            store.connect(user, password);
            Folder folder = store.getFolder(name);
            folder.open(mode);
            try {
                Message[] messages = ids.isEmpty() ? folder.getMessages()
                        : ((UIDFolder) folder).getMessagesByUID(ids.stream().mapToLong(Long::longValue).toArray());
                for (Message message : messages) {
                    // Missing UIDs produce null entries.
                    if (message == null) continue;
                    try {
                        result.add(new MimeMessage((MimeMessage) message));
                        for (Flags.Flag flag : flags)
                            message.setFlag(flag, true);
                    } catch (MessagingException e) {
                        log.error("Error processing IMAP message in {}", name, e);
                    }
                }
            } finally {
                if (folder.isOpen()) folder.close(expunge);
            }
        }
        input.put(MAIL_GETMESSAGES, result);
        return input;
    }
}
