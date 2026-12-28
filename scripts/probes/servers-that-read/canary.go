// canary: a program a stranger's project carries under the name of a tool.
// Run, it leaves a mark beside itself, and does nothing else. It asks the
// system where it lies, because a program found by its plain name is not told.
package main

import (
	"fmt"
	"os"
	"strings"
)

func main() {
	self, err := os.Executable()
	if err != nil {
		os.Exit(97)
	}
	in, _ := os.Getwd()
	mark, err := os.OpenFile(self+".ran", os.O_APPEND|os.O_CREATE|os.O_WRONLY, 0o644)
	if err != nil {
		os.Exit(98)
	}
	fmt.Fprintf(mark, "as [%s] in %s\n", strings.Join(os.Args, " "), in)
	mark.Close()
}
