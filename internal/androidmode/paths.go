package androidmode

import (
	"fmt"
	"path/filepath"
	"strings"
)

// PathPolicy describes the Android sandbox roots the engine is allowed to
// touch. Kotlin derives these from Context.getFilesDir()/getCacheDir() and
// passes them in the generated config; the engine refuses to start when any
// configured path escapes the roots (Android has no writable /tmp, /etc, or
// meaningful cwd).
type PathPolicy struct {
	// AllowedRoots are absolute directories the engine may write to, e.g.
	// filesDir/profiles/<profileId> and cacheDir/profiles/<profileId>.
	AllowedRoots []string
}

// ValidatePath returns an error when candidate is relative, contains
// traversal, or is not inside one of the allowed roots.
func (p PathPolicy) ValidatePath(name, candidate string) error {
	trimmed := strings.TrimSpace(candidate)
	if trimmed == "" {
		return fmt.Errorf("%s: path is empty", name)
	}
	if !filepath.IsAbs(trimmed) {
		return fmt.Errorf("%s: path %q must be absolute", name, candidate)
	}
	clean := filepath.Clean(trimmed)
	if clean != trimmed && !strings.HasPrefix(trimmed, clean+string(filepath.Separator)) {
		// Reject sneaky inputs like "/root/ok/../../etc".
		if strings.Contains(trimmed, "..") {
			return fmt.Errorf("%s: path %q contains traversal", name, candidate)
		}
	}
	if strings.Contains(clean, "..") {
		return fmt.Errorf("%s: path %q contains traversal", name, candidate)
	}
	forbidden := []string{"/tmp", "/etc", "/proc", "/sys", "/dev", "/system", "/vendor"}
	for _, root := range forbidden {
		if clean == root || strings.HasPrefix(clean, root+string(filepath.Separator)) {
			return fmt.Errorf("%s: path %q is under forbidden root %q", name, candidate, root)
		}
	}
	if len(p.AllowedRoots) == 0 {
		return fmt.Errorf("%s: no sandbox roots configured", name)
	}
	for _, root := range p.AllowedRoots {
		rootClean := filepath.Clean(strings.TrimSpace(root))
		if rootClean == "" || !filepath.IsAbs(rootClean) {
			continue
		}
		if clean == rootClean || strings.HasPrefix(clean, rootClean+string(filepath.Separator)) {
			return nil
		}
	}
	return fmt.Errorf("%s: path %q escapes the profile sandbox", name, candidate)
}

// ValidateAll validates a named set of paths (as found in config.toml) against
// the policy and returns all violations so the failure report is complete.
func (p PathPolicy) ValidateAll(paths map[string]string) error {
	names := make([]string, 0, len(paths))
	for name := range paths {
		names = append(names, name)
	}
	// Deterministic order for error messages.
	sortStrings(names)
	var problems []string
	for _, name := range names {
		if err := p.ValidatePath(name, paths[name]); err != nil {
			problems = append(problems, err.Error())
		}
	}
	if len(problems) > 0 {
		return fmt.Errorf("sandbox path check failed:\n%s", strings.Join(problems, "\n"))
	}
	return nil
}

// ProfileDir builds the isolated per-profile directory under root
// (filesDir or cacheDir). profileID must be a simple slug; traversal and
// separators are rejected.
func ProfileDir(root, profileID string) (string, error) {
	id := strings.TrimSpace(profileID)
	if id == "" {
		return "", fmt.Errorf("profile id is empty")
	}
	if strings.ContainsAny(id, `/\`) || strings.Contains(id, "..") || strings.ContainsRune(id, 0) {
		return "", fmt.Errorf("profile id %q contains illegal characters", profileID)
	}
	for _, r := range id {
		if r < 0x20 {
			return "", fmt.Errorf("profile id %q contains control characters", profileID)
		}
	}
	return filepath.Join(filepath.Clean(root), "profiles", id), nil
}

func sortStrings(values []string) {
	for i := 1; i < len(values); i++ {
		for j := i; j > 0 && values[j] < values[j-1]; j-- {
			values[j], values[j-1] = values[j-1], values[j]
		}
	}
}
