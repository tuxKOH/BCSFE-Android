package io.github.tuxkoh.bcsfe.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Explicit local edit allowlist shared by the parser and the manual picker. */
public final class BatchPlan {
    public static final int MAX_LINES = 100;
    public static final int MAX_CHARS = 32768;

    public enum Field {
        REGION, VERSION, ROW, ID, VALUE, AMOUNT, MINUTES, CHAPTER, STAGE, STAR, GRADE,
        FIRST, LAST, CROWNS, CLEARS, HOURS, MIN, SEC, CAT, SEED, MAP, PART,
        PROGRESS, SCORE, LEVEL, PLUS, HELPER1, HELPER2, HELPER3, HELPER4, HELPER5
    }

    interface Edit { void apply(SaveDocument doc, int[] args); }

    public static final class Action {
        public final String path;
        private final Field[] fields;
        private final Edit edit;
        Action(String path, Edit edit, Field... fields) {
            this.path = path;
            this.edit = edit;
            this.fields = fields;
        }
        public Field[] fields() { return fields.clone(); }
    }

    public static final class Failure extends IllegalArgumentException {
        public final int line;
        Failure(int line, RuntimeException reason) {
            super("Invalid batch line " + line, reason);
            this.line = line;
        }
    }

    private static final Map<String,Action> ACTIONS = BatchActions.catalog();
    private static final Pattern OUTBREAK = Pattern.compile("4-2-4-([0-9]+)-([123])(?:-([0-9]+))?");
    private static final Pattern CATS = Pattern.compile("3-1-1-([0-9]+|\\([0-9, ]+\\))(?:-([1-5]))?(?=\\s|$)");
    private final List<Command> commands = new ArrayList<>();

    public static java.util.Collection<Action> actions() { return ACTIONS.values(); }

    public static final class Command {
        public final String path;
        public final int line;
        private final int[] args;
        private final int[] cats;
        private Command(String path, int[] args, int[] cats, int line) {
            this.path=path;
            this.args=args;
            this.cats=cats;
            this.line=line;
        }
        public int count() { return cats.length; }
        public int arg(int i) { return args[i]; }
        public int arity() { return args.length; }
        public String values() {
            if (path.startsWith("7-")) return Integer.toUnsignedString(args[0]);
            return Arrays.stream(args).mapToObj(String::valueOf).collect(java.util.stream.Collectors.joining(" · "));
        }
        private void apply(SaveDocument doc) {
            if (cats.length==0) {
                ACTIONS.get(path).edit.apply(doc,args);
                return;
            }
            for (int id : cats) {
                if (id>=doc.catCount()) throw new IllegalArgumentException();
                switch (path) {
                    case "3-1-1-1" -> doc.setCatUnlocked(id,args[0]==1);
                    case "3-1-1-2" -> doc.setCatBaseLevel(id,args[0]);
                    case "3-1-1-3" -> {
                        if (args[0]>doc.catMaxPlusLevel(id)) throw new IllegalArgumentException();
                        doc.setCatPlusLevel(id,args[0]);
                    }
                    case "3-1-1-4" -> doc.setCatCurrentForm(id,args[0]);
                    case "3-1-1-5" -> doc.resetCat(id);
                    default -> throw new IllegalArgumentException();
                }
            }
        }
    }

    private static int number(String text,boolean unsigned) {
        if (!text.matches("[0-9]+")) throw new IllegalArgumentException();
        return unsigned ? Integer.parseUnsignedInt(text) : Integer.parseInt(text);
    }

    private static Command catCommand(Matcher match, String text, int line) {
        String target=match.group(1);
        if (target.startsWith("(")) target=target.substring(1,target.length()-1);
        int[] ids=Arrays.stream(target.split(",",-1)).map(String::trim)
                .mapToInt(Integer::parseInt).distinct().toArray();
        String field=match.group(2)==null ? "1" : match.group(2);
        String arg=text.substring(match.end()).trim();
        int[] args;
        if ("5".equals(field)) {
            if (!arg.isEmpty()) throw new IllegalArgumentException();
            args=new int[0];
        } else if ("1".equals(field)) {
            if (!arg.equalsIgnoreCase("true") && !arg.equalsIgnoreCase("false")) throw new IllegalArgumentException();
            args=new int[]{Boolean.parseBoolean(arg) ? 1 : 0};
        } else {
            int value=number(arg,false);
            if ("2".equals(field) && (value<1 || value>60) || "4".equals(field) && value>3)
                throw new IllegalArgumentException();
            args=new int[]{value};
        }
        return new Command("3-1-1-"+field,args,ids,line);
    }

    public static Command parseLine(String raw,int line) {
        try {
            if (raw.length()>MAX_CHARS || raw.indexOf('\n')>=0 || raw.indexOf('\r')>=0)
                throw new IllegalArgumentException();
            String text=Normalizer.normalize(raw,Normalizer.Form.NFKC).trim();
            Matcher match=CATS.matcher(text);
            if (match.lookingAt()) return catCommand(match,text,line);
            String[] parts=text.split("\\s+");
            String path=parts[0];
            // The outbreak menu selects the chapter before the action.
            if (path.startsWith("4-2-4-")) {
                Matcher outbreak=OUTBREAK.matcher(path);
                if (!outbreak.matches() || parts.length!=1) throw new IllegalArgumentException();
                path="4-2-4-"+outbreak.group(2);
                parts=outbreak.group(3)==null ? new String[]{path,outbreak.group(1)}
                        : new String[]{path,outbreak.group(1),outbreak.group(3)};
            }
            Action action=ACTIONS.get(path);
            // Numbered menu selections may follow the path, e.g. 1-3-8 or 2-5-1-2 50.
            java.util.ArrayDeque<String> inputs=new java.util.ArrayDeque<>();
            for (int i=1; i<parts.length; i++) inputs.add(parts[i]);
            while (action==null && path.contains("-") && inputs.size()<6) {
                int sep=path.lastIndexOf('-');
                inputs.addFirst(path.substring(sep+1));
                path=path.substring(0,sep);
                action=ACTIONS.get(path);
            }
            if (action==null || inputs.size()!=action.fields.length) throw new IllegalArgumentException();
            int packed=inputs.size()-(parts.length-1);
            int[] args=new int[inputs.size()];
            for (int i=0; i<args.length; i++) {
                Field field=action.fields[i];
                if (i < packed && !switch (field) {
                    case REGION, VERSION, ROW, ID, CHAPTER, STAGE, CAT, MAP, PART, STAR -> true;
                    default -> false;
                }) throw new IllegalArgumentException();
                args[i]=number(inputs.removeFirst(),field==Field.SEED);
                if ((field==Field.ROW || field==Field.CHAPTER || field==Field.VERSION ||
                        field==Field.REGION || field==Field.CROWNS) && args[i]<1) throw new IllegalArgumentException();
            }
            if (path.equals("1-2") && args[0]>SaveDocument.Region.values().length) throw new IllegalArgumentException();
            if (path.equals("2-3-4") && args[0]>1) throw new IllegalArgumentException();
            return new Command(path,args,new int[0],line);
        } catch (RuntimeException error) { throw new Failure(line,error); }
    }

    public static BatchPlan parse(String text) {
        if (text.length()>MAX_CHARS) throw new Failure(1,null);
        BatchPlan plan=new BatchPlan();
        int line=0;
        for (String raw : text.split("\\r\\n|[\\r\\n]")) {
            line++;
            if (raw.trim().isEmpty()) continue;
            if (plan.commands.size()>=MAX_LINES) throw new Failure(line,null);
            plan.commands.add(parseLine(raw,line));
        }
        if (plan.commands.isEmpty()) throw new Failure(1,null);
        return plan;
    }

    public int size() { return commands.size(); }

    public boolean hasUpgradeWarning(SaveDocument document) {
        for (Command c : commands) {
            if (!c.path.equals("3-4-5")) continue;
            int index=c.arg(0)-1;
            if (index>=document.specialSkillCount()) continue;
            int limit=c.arg(1)==1 ? document.specialSkillNormalBaseLimit(index) : document.specialSkillNormalPlusLimit(index);
            if (c.arg(2)>limit) return true;
        }
        return false;
    }

    public SaveDocument prepare(byte[] snapshot) {
        return prepare(snapshot,null);
    }

    public SaveDocument prepare(byte[] snapshot, java.util.function.Function<SaveDocument,boolean[]> abnormal) {
        return SaveDocument.batchDraft(snapshot, draft -> {
            for (Command command : commands) {
                try {
                    if (command.path.startsWith("1-")) draft.runBatchConversion(() -> command.apply(draft));
                    else if (command.path.equals("3-1-7") && abnormal!=null) draft.removeCats(abnormal.apply(draft));
                    else command.apply(draft);
                } catch (RuntimeException error) { throw new Failure(command.line,error); }
            }
        });
    }
}
