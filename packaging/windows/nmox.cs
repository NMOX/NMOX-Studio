// The nmox command as Windows' own shells see it (3.24.23, ledger 185). cmd
// and PowerShell look for nmox.exe before nmox.cmd, and this hands everything
// to nmox.cmd beside it, which keeps the rules.
//
// PowerShell puts an argument for a command file in quotes only when it has a
// space in it, and cmd.exe then reads the rest of the line as its own: a file
// named a&ran&b.txt started the ran.cmd of the folder. A program is given its
// line as it is. The line for cmd.exe is made here and travels in a variable,
// as the sh script beside it does for Git: cmd reads the value once, in
// quotes nothing in it is a command, and a % stays a %. /d and /v:off keep
// what the person set for their own cmd out of it.
//
// A quote only opens and closes here, and a \ before it is a \: PowerShell
// 5.1 writes a folder completed with Tab as "my dir\", which the usual rule
// reads as my dir" and everything after it. No name on Windows has a quote,
// so an argument with one in it is refused: it would come apart here.
//
// Compiled by the installer's build with the compiler that Windows brings
// (C# 5). nmox.ps1 would be refused by the script policy Windows starts with.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Text;

static class Nmox
{
    static int Main()
    {
        List<string> typed = Typed(Environment.CommandLine);
        if (typed == null)
        {
            return Refused("a quote inside a name or an option cannot be handed on");
        }
        bool network = Environment.CurrentDirectory.StartsWith(@"\\");
        StringBuilder line = new StringBuilder("\"" + Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "nmox.cmd") + "\"");
        for (int i = 1; i < typed.Count; i++)
        {
            if (typed[i].Length == 0 || HoldsControl(typed[i]))
            {
                return Refused(typed[i] + ": no such file or folder");
            }
            if (network && !typed[i].StartsWith("-") && !typed[i].StartsWith(@"\\") && !(typed[i].Length > 1 && typed[i][1] == ':'))
            {
                // cmd cannot stand in a folder of another computer: it goes to
                // C:\Windows, and would look for the name there
                return Refused(typed[i] + ": in a network folder, give the whole path, from \\\\ on");
            }
            line.Append(" \"").Append(typed[i]).Append('"');
        }
        if (line.Length >= 8000) // past 8191 cmd drops the line and says nothing
        {
            return Refused("too many names for one command");
        }
        Environment.SetEnvironmentVariable("NMOX_RUN", line.ToString());
        Console.CancelKeyPress += delegate(object sender, ConsoleCancelEventArgs e) { e.Cancel = true; }; // cmd hears it too, and answers
        ProcessStartInfo cmd = new ProcessStartInfo(Path.Combine(Environment.SystemDirectory, "cmd.exe"), "/d /v:off /c %NMOX_RUN%");
        cmd.UseShellExecute = false;
        if (network)
        {
            cmd.WorkingDirectory = Environment.SystemDirectory; // where it would end up, without its remark
        }
        using (Process run = Process.Start(cmd))
        {
            run.WaitForExit();
            return run.ExitCode;
        }
    }

    static int Refused(string why)
    {
        Console.Error.WriteLine("nmox: " + why);
        return 2;
    }

    static bool HoldsControl(string name)
    {
        foreach (char c in name)
        {
            if (c < ' ')
            {
                return true;
            }
        }
        return false;
    }

    /// The words of a command line, the program's own name first; null when one of them has a quote in it.
    static List<string> Typed(string line)
    {
        List<string> words = new List<string>();
        StringBuilder word = null;
        bool quoted = false;
        for (int i = 0; i < line.Length; i++)
        {
            char c = line[i];
            if (c == '"' && i > 0 && line[i - 1] == '\\' && i + 1 < line.Length && line[i + 1] != ' ' && line[i + 1] != '\t')
            {
                return null; // \" in the middle of a word is how PowerShell 7 writes one
            }
            if (!quoted && (c == ' ' || c == '\t'))
            {
                if (word != null)
                {
                    words.Add(word.ToString());
                }
                word = null;
                continue;
            }
            word = word ?? new StringBuilder();
            if (c == '"')
            {
                quoted = !quoted;
            }
            else
            {
                word.Append(c);
            }
        }
        if (word != null)
        {
            words.Add(word.ToString());
        }
        return quoted ? null : words;
    }
}
