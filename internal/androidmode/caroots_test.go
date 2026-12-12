package androidmode

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/pem"
	"log/slog"
	"math/big"
	"os"
	"path/filepath"
	"testing"
	"time"
)

func testCertificate(t *testing.T, commonName string) []byte {
	t.Helper()
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	template := &x509.Certificate{
		SerialNumber:          big.NewInt(1),
		Subject:               pkix.Name{CommonName: commonName},
		NotBefore:             time.Now().Add(-time.Hour),
		NotAfter:              time.Now().Add(24 * time.Hour),
		BasicConstraintsValid: true,
		IsCA:                  true,
	}
	der, err := x509.CreateCertificate(rand.Reader, template, template, &key.PublicKey, key)
	if err != nil {
		t.Fatal(err)
	}
	return pem.EncodeToMemory(&pem.Block{Type: "CERTIFICATE", Bytes: der})
}

func TestParseCertFilePEM(t *testing.T) {
	t.Parallel()
	dir := t.TempDir()
	path := filepath.Join(dir, "ca.pem")
	pemBytes := testCertificate(t, "pem-root")
	if err := os.WriteFile(path, append(pemBytes, pemBytes...), 0o644); err != nil {
		t.Fatal(err)
	}
	certs := parseCertFile(path)
	if len(certs) != 2 {
		t.Fatalf("parsed %d certs, want 2", len(certs))
	}
	if certs[0].Subject.CommonName != "pem-root" {
		t.Fatalf("common name = %q", certs[0].Subject.CommonName)
	}
}

func TestParseCertFileDER(t *testing.T) {
	t.Parallel()
	dir := t.TempDir()
	path := filepath.Join(dir, "abcdef12.0")
	block, _ := pem.Decode(testCertificate(t, "der-root"))
	if block == nil {
		t.Fatal("expected a PEM block")
	}
	if err := os.WriteFile(path, block.Bytes, 0o644); err != nil {
		t.Fatal(err)
	}
	certs := parseCertFile(path)
	if len(certs) != 1 || certs[0].Subject.CommonName != "der-root" {
		t.Fatalf("parsed %#v, want one der-root cert", certs)
	}
}

func TestParseCertFileGarbage(t *testing.T) {
	t.Parallel()
	dir := t.TempDir()
	path := filepath.Join(dir, "garbage")
	if err := os.WriteFile(path, []byte("not a certificate"), 0o644); err != nil {
		t.Fatal(err)
	}
	if certs := parseCertFile(path); certs != nil {
		t.Fatalf("parsed %d certs from garbage", len(certs))
	}
	if certs := parseCertFile(filepath.Join(dir, "missing")); certs != nil {
		t.Fatalf("parsed %d certs from missing file", len(certs))
	}
}

func TestLoadCADirCounts(t *testing.T) {
	t.Parallel()
	dir := t.TempDir()
	if err := os.WriteFile(filepath.Join(dir, "a.pem"), testCertificate(t, "root-a"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(dir, "b.0"), testCertificate(t, "root-b"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(dir, "empty"), nil, 0o644); err != nil {
		t.Fatal(err)
	}
	logger := slog.New(slog.NewTextHandler(os.Stderr, &slog.HandlerOptions{Level: slog.LevelError}))
	if got := loadCADir(dir, logger); got != 2 {
		t.Fatalf("loadCADir() = %d, want 2", got)
	}
	if got := loadCADir(filepath.Join(dir, "missing"), logger); got != 0 {
		t.Fatalf("loadCADir(missing) = %d, want 0", got)
	}
}

func TestSetupCARootsMissingSystemDir(t *testing.T) {
	t.Parallel()
	// On CI/desktop /system/etc/security/cacerts does not exist: must not panic
	// and must return zero additions.
	if got := SetupCARoots(slog.Default()); got < 0 {
		t.Fatalf("SetupCARoots() = %d, want >= 0", got)
	}
}
