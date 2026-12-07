package com.bbsvfx.vfx.loader;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight, zero-dependency parser for text-serialized UnityYAML ({@code .prefab}, {@code .mat}).
 */
public final class UnityYamlParser
{
    private static final Pattern DOC_HEADER = Pattern.compile("^---\\s+!u!(-?\\d+)\\s+&(-?\\d+)");

    private UnityYamlParser()
    {}

    public static List<UnityDocument> parse(Path file) throws IOException
    {
        return parse(file, false);
    }

    public static Map<String, Object> parseMetadata(Path file) throws IOException
    {
        return parse(file, true).get(0).root;
    }

    private static List<UnityDocument> parse(Path file, boolean metadata) throws IOException
    {
        List<UnityDocument> documents = new ArrayList<>();
        UnityDocument current = metadata ? new UnityDocument(0, 0) : null;
        if (metadata)
        {
            documents.add(current);
        }
        Deque<StackFrame> stack = new ArrayDeque<>();

        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8))
        {
            String rawLine;
            while ((rawLine = reader.readLine()) != null)
            {
                if (rawLine.isEmpty() || rawLine.startsWith("%"))
                {
                    continue;
                }

                Matcher header = DOC_HEADER.matcher(rawLine);
                if (header.find())
                {
                    current = new UnityDocument(
                        Integer.parseInt(header.group(1)),
                        Long.parseLong(header.group(2))
                    );
                    documents.add(current);
                    stack.clear();
                    continue;
                }

                if (current == null)
                {
                    continue;
                }

                int indent = countLeadingSpaces(rawLine);
                String trimmed = rawLine.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#"))
                {
                    continue;
                }

                if (!metadata && indent == 0 && trimmed.endsWith(":") && !trimmed.startsWith("-"))
                {
                    current.typeName = trimmed.substring(0, trimmed.length() - 1).trim();
                    stack.clear();
                    stack.push(new StackFrame(-1, current.root, false, null, null));
                    continue;
                }

                if (stack.isEmpty())
                {
                    stack.push(new StackFrame(-1, current.root, false, null, null));
                }

                boolean isListLine = trimmed.startsWith("- ") || "-".equals(trimmed);

                while (stack.size() > 1)
                {
                    StackFrame top = stack.peek();
                    if (isListLine)
                    {
                        if (top.indent > indent)
                        {
                            stack.pop();
                            continue;
                        }
                        if (top.indent == indent)
                        {
                            if (top.isList)
                            {
                                break;
                            }
                            if (top.container instanceof Map<?, ?> m && m.isEmpty() && top.parentMap != null)
                            {
                                break;
                            }
                            stack.pop();
                            continue;
                        }
                        break;
                    }
                    else
                    {
                        if (top.indent >= indent)
                        {
                            stack.pop();
                            continue;
                        }
                        break;
                    }
                }

                StackFrame frame = stack.peek();

                if (isListLine)
                {
                    String afterDash = trimmed.length() > 1 ? trimmed.substring(1).trim() : "";
                    List<Object> list = ensureList(stack, frame, indent);

                    if (afterDash.isEmpty())
                    {
                        Map<String, Object> itemMap = new LinkedHashMap<>();
                        list.add(itemMap);
                        stack.push(new StackFrame(indent + 1, itemMap, false, null, null));
                    }
                    else if (afterDash.startsWith("{") && afterDash.endsWith("}"))
                    {
                        list.add(parseFlowMap(afterDash));
                    }
                    else
                    {
                        int colon = findColon(afterDash);
                        if (colon > 0)
                        {
                            Map<String, Object> itemMap = new LinkedHashMap<>();
                            list.add(itemMap);
                            stack.push(new StackFrame(indent + 1, itemMap, false, null, null));
                            String key = afterDash.substring(0, colon).trim();
                            String val = afterDash.substring(colon + 1).trim();
                            putEntry(itemMap, key, val, indent + 2, stack);
                        }
                        else
                        {
                            list.add(afterDash);
                        }
                    }
                }
                else
                {
                    int colon = findColon(trimmed);
                    if (colon <= 0)
                    {
                        continue;
                    }

                    String key = trimmed.substring(0, colon).trim();
                    String val = trimmed.substring(colon + 1).trim();

                    if (frame.container instanceof Map<?, ?>)
                    {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> map = (Map<String, Object>) frame.container;
                        putEntry(map, key, val, indent, stack);
                    }
                }
            }
        }

        return documents;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> ensureList(Deque<StackFrame> stack, StackFrame top, int indent)
    {
        if (top.isList && top.container instanceof List<?> list)
        {
            return (List<Object>) list;
        }

        if (top.container instanceof Map<?, ?> map && map.isEmpty() && top.parentMap != null && top.parentKey != null)
        {
            List<Object> list = new ArrayList<>();
            top.parentMap.put(top.parentKey, list);
            stack.pop();
            stack.push(new StackFrame(indent, list, true, top.parentMap, top.parentKey));
            return list;
        }

        if (top.container instanceof Map<?, ?> map && !map.isEmpty())
        {
            Map<String, Object> m = (Map<String, Object>) map;
            String lastKey = null;
            for (String k : m.keySet()) lastKey = k;
            if (lastKey != null && m.get(lastKey) instanceof Map<?, ?> childMap && childMap.isEmpty())
            {
                List<Object> list = new ArrayList<>();
                m.put(lastKey, list);
                stack.push(new StackFrame(indent, list, true, m, lastKey));
                return list;
            }
        }

        List<Object> fallback = new ArrayList<>();
        stack.push(new StackFrame(indent, fallback, true, null, null));
        return fallback;
    }

    private static void putEntry(Map<String, Object> target, String key, String val, int indent, Deque<StackFrame> stack)
    {
        if (val.isEmpty() || "[]".equals(val) || "{}".equals(val))
        {
            if ("[]".equals(val))
            {
                target.put(key, new ArrayList<>());
            }
            else if ("{}".equals(val))
            {
                target.put(key, new LinkedHashMap<>());
            }
            else
            {
                Map<String, Object> child = new LinkedHashMap<>();
                target.put(key, child);
                stack.push(new StackFrame(indent, child, false, target, key));
            }
        }
        else if (val.startsWith("{") && val.endsWith("}"))
        {
            target.put(key, parseFlowMap(val));
        }
        else
        {
            target.put(key, val);
        }
    }

    private static Map<String, Object> parseFlowMap(String text)
    {
        Map<String, Object> map = new LinkedHashMap<>();
        String inner = text.substring(1, text.length() - 1).trim();
        if (inner.isEmpty())
        {
            return map;
        }

        String[] parts = inner.split(",");
        for (String part : parts)
        {
            int idx = part.indexOf(':');
            if (idx > 0)
            {
                String k = part.substring(0, idx).trim();
                String v = part.substring(idx + 1).trim();
                map.put(k, v);
            }
        }
        return map;
    }

    private static int findColon(String s)
    {
        int idx = s.indexOf(':');
        if (idx <= 0) return -1;
        if (idx + 1 < s.length() && s.charAt(idx + 1) != ' ')
        {
            return -1;
        }
        return idx;
    }

    private static int countLeadingSpaces(String line)
    {
        int i = 0;
        while (i < line.length() && line.charAt(i) == ' ')
        {
            i++;
        }
        return i;
    }

    private record StackFrame(int indent, Object container, boolean isList, Map<String, Object> parentMap, String parentKey) {}

    public static final class UnityDocument
    {
        public final int classId;
        public final long fileId;
        public String typeName = "";
        public final Map<String, Object> root = new LinkedHashMap<>();

        public UnityDocument(int classId, long fileId)
        {
            this.classId = classId;
            this.fileId = fileId;
        }
    }
}
