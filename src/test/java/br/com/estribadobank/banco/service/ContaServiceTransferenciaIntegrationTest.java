package br.com.estribadobank.banco.service;

import br.com.estribadobank.banco.Exception.ContaException;
import br.com.estribadobank.banco.model.entity.Cliente;
import br.com.estribadobank.banco.model.entity.Conta;
import br.com.estribadobank.banco.model.entity.ContaCorrente;
import br.com.estribadobank.banco.model.entity.ContaPagamento;
import br.com.estribadobank.banco.repository.ClienteRepository;
import br.com.estribadobank.banco.repository.ContaRepository;
import br.com.estribadobank.banco.repository.TransacaoRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
class ContaServiceTransferenciaIntegrationTest {

    @Autowired
    private ContaService contaService;

    @Autowired
    private ClienteRepository clienteRepository;

    @MockitoSpyBean
    private ContaRepository contaRepository;

    @Autowired
    private TransacaoRepository transacaoRepository;

    @AfterEach
    void limparBanco() {
        Mockito.reset(contaRepository);
        transacaoRepository.deleteAll();
        contaRepository.deleteAll();
        clienteRepository.deleteAll();
    }

    private Cliente salvarClienteLogado(String cpf, BigDecimal renda) {
        Cliente cliente = new Cliente(
                cpf,
                "Cliente Teste",
                LocalDate.of(1996, 8, 20),
                "85999990000",
                "Rua de Teste, 100",
                renda,
                cpf.replaceAll("\\D", "") + "@estribadobank.com",
                "senhaSegura123"
        );
        cliente.setLogado(true);
        return clienteRepository.save(cliente);
    }

    @Test
    void devePersistirDebitoCreditoEHistoricoNaTransferenciaComSucesso() {
        Cliente clienteOrigem = salvarClienteLogado("123.123.123-01", new BigDecimal("4000.00"));
        Cliente clienteDestino = salvarClienteLogado("123.123.123-02", new BigDecimal("4000.00"));

        Conta contaOrigem = new ContaCorrente(clienteOrigem);
        contaOrigem.setSaldo(new BigDecimal("1000.00"));
        contaOrigem.atualizarLimite();
        contaOrigem = contaRepository.save(contaOrigem);

        Conta contaDestino = new ContaCorrente(clienteDestino);
        contaDestino.setSaldo(new BigDecimal("200.00"));
        contaDestino.atualizarLimite();
        contaDestino = contaRepository.save(contaDestino);

        contaService.realizarTransferencia(contaOrigem.getId(), contaDestino.getId(), new BigDecimal("300.00"));

        Conta origemAtualizada = contaRepository.findById(contaOrigem.getId()).orElseThrow();
        Conta destinoAtualizada = contaRepository.findById(contaDestino.getId()).orElseThrow();

        assertEquals(0, new BigDecimal("700.00").compareTo(origemAtualizada.getSaldo()));
        assertEquals(0, new BigDecimal("500.00").compareTo(destinoAtualizada.getSaldo()));
        assertEquals(1, transacaoRepository.count());
    }

    @Test
    void deveReverterTransferenciaCompletaQuandoFalharNaPersistenciaDaContaDestino() {
        Cliente clienteOrigem = salvarClienteLogado("321.321.321-01", new BigDecimal("4000.00"));
        Cliente clienteDestino = salvarClienteLogado("321.321.321-02", new BigDecimal("4000.00"));

        Conta contaOrigem = new ContaCorrente(clienteOrigem);
        contaOrigem.setSaldo(new BigDecimal("1000.00"));
        contaOrigem.atualizarLimite();
        contaOrigem = contaRepository.save(contaOrigem);

        Conta contaDestino = new ContaCorrente(clienteDestino);
        contaDestino.setSaldo(new BigDecimal("250.00"));
        contaDestino.atualizarLimite();
        contaDestino = contaRepository.save(contaDestino);

        final var idDestino = contaDestino.getId();
        doThrow(new DataAccessResourceFailureException("Falha simulada ao persistir conta destino"))
                .when(contaRepository)
                .save(argThat(conta -> conta != null && idDestino.equals(conta.getId())));

        final var idOrigem = contaOrigem.getId();
        assertThrows(DataAccessResourceFailureException.class,
                () -> contaService.realizarTransferencia(idOrigem, idDestino, new BigDecimal("400.00")));

        Mockito.reset(contaRepository);

        Conta origemAposFalha = contaRepository.findById(idOrigem).orElseThrow();
        Conta destinoAposFalha = contaRepository.findById(idDestino).orElseThrow();

        assertEquals(0, new BigDecimal("1000.00").compareTo(origemAposFalha.getSaldo()));
        assertEquals(0, new BigDecimal("250.00").compareTo(destinoAposFalha.getSaldo()));
        assertEquals(0, transacaoRepository.count());
    }

    @Test
    void deveManterSaldosEHistoricoIntactosQuandoTransferenciaExcederTetoDaContaPagamento() {
        Cliente clienteOrigem = salvarClienteLogado("456.456.456-01", new BigDecimal("1800.00"));
        Cliente clienteDestino = salvarClienteLogado("456.456.456-02", new BigDecimal("4000.00"));

        Conta contaOrigem = new ContaPagamento(clienteOrigem);
        contaOrigem.setSaldo(new BigDecimal("6000.00"));
        contaOrigem.atualizarLimite();
        contaOrigem = contaRepository.save(contaOrigem);

        Conta contaDestino = new ContaCorrente(clienteDestino);
        contaDestino.setSaldo(new BigDecimal("100.00"));
        contaDestino.atualizarLimite();
        contaDestino = contaRepository.save(contaDestino);

        final var idOrigem = contaOrigem.getId();
        final var idDestino = contaDestino.getId();

        assertThrows(ContaException.ContaSemPermissaoException.class,
                () -> contaService.realizarTransferencia(idOrigem, idDestino, new BigDecimal("5000.00")));

        Conta origemAposRecusa = contaRepository.findById(idOrigem).orElseThrow();
        Conta destinoAposRecusa = contaRepository.findById(idDestino).orElseThrow();

        assertEquals(0, new BigDecimal("6000.00").compareTo(origemAposRecusa.getSaldo()));
        assertEquals(0, new BigDecimal("100.00").compareTo(destinoAposRecusa.getSaldo()));
        assertEquals(0, transacaoRepository.count());
    }
}
